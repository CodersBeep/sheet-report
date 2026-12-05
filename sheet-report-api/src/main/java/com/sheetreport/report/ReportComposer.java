package com.sheetreport.report;

import com.sheetreport.analytics.AnalyticsService;
import com.sheetreport.analytics.DateParser;
import com.sheetreport.analytics.Granularity;
import com.sheetreport.analytics.MetricResult;
import com.sheetreport.common.DataTable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Fills a report specification with values computed deterministically from a dataset.
 * Every metric comes from a column the user chose explicitly; nothing is inferred from column order.
 * See docs/phase1-report-contract.md for the definition of periods, buckets, comparisons and grouping.
 */
@Service
public class ReportComposer {

    static final int NOTES_LIMIT = 5000;
    static final int DEFAULT_CHART_TOP_N = 12;
    private static final String OTHER = "Other";
    private static final String BLANK = "(blank)";
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US);

    private final AnalyticsService analytics;

    public ReportComposer(AnalyticsService analytics) {
        this.analytics = analytics;
    }

    /** The report period: rows split into gap-filled, chronological buckets of the chosen size. */
    private record Period(String column, Granularity granularity, Map<LocalDate, List<Map<String, Object>>> buckets,
                          List<Map<String, Object>> datedRows, List<String> warnings, LocalDate min, LocalDate max,
                          Map<Map<String, Object>, LocalDate> rowDates) { }

    public ReportSpecification compose(ReportSpecification spec, DataTable table) {
        String unit = spec.getCurrency() == null ? "" : spec.getCurrency().trim();
        List<MetricResult> allMetrics = new ArrayList<>();
        List<ReportSpecification.Section> sections = spec.getSections() == null ? List.of() : spec.getSections();

        Period period = buildPeriod(spec, table);
        if (period != null && !period.buckets().isEmpty()) {
            spec.setPeriodStart(period.min().toString());
            spec.setPeriodEnd(period.max().toString());
        } else {
            spec.setPeriodStart(null);
            spec.setPeriodEnd(null);
        }
        spec.setTitle(ReportTitle.resolve(spec.getTitle(), spec.getPeriodStart(), spec.getPeriodEnd()));

        for (ReportSpecification.Section s : sections) {
            List<String> cols = s.getDataPoints() == null ? List.of() : s.getDataPoints();
            s.setWarnings(new ArrayList<>());
            switch (s.getType() == null ? "" : s.getType()) {
                case "kpi" -> {
                    s.setMetrics(kpi(table, s, cols, unit, period, HtmlReportRenderer.kpiMoneyColumns(spec)));
                    allMetrics.addAll(s.getMetrics());
                }
                case "chart" -> {
                    if (isBlank(s.getGroupBy())) rawChart(table, s, cols);
                    else grouped(table, s, period, false);
                }
                case "table" -> grouped(table, s, period, true);
                case "notes" -> s.setText(notes(s.getText()));
                default -> { }
            }
            if (s.getWarnings().isEmpty()) s.setWarnings(null);
        }
        String summary = summary(spec, sections, unit);
        for (ReportSpecification.Section s : sections) {
            if ("summary".equals(s.getType())) s.setText(summary);
        }
        spec.setSections(sections);
        return spec;
    }

    // ---------------------------------------------------------------- notes

    private String notes(String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.length() > NOTES_LIMIT) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Notes are limited to 5,000 characters.");
        return t;
    }

    // ---------------------------------------------------------------- period

    private Period buildPeriod(ReportSpecification spec, DataTable table) {
        String col = blankToNull(spec.getPeriodColumn());
        if (col == null) return null;
        Granularity g = Granularity.from(spec.getGranularity());
        List<Map<String, Object>> rows = rowsOf(table);
        List<String> warnings = new ArrayList<>();
        Map<LocalDate, List<Map<String, Object>>> buckets = new LinkedHashMap<>();
        List<Map<String, Object>> dated = new ArrayList<>();

        if (rows.stream().noneMatch(r -> r.containsKey(col))) {
            warnings.add("Column \"" + col + "\" was not found in the data.");
            return new Period(col, g, buckets, dated, warnings, null, null, new java.util.IdentityHashMap<>());
        }
        DateParser.ColumnDates parsed = DateParser.parseColumn(rows.stream().map(r -> r.get(col)).toList());
        if (parsed.unreadable() > 0) {
            warnings.add(parsed.unreadable() + " row(s) have no readable date in \"" + col + "\" and were left out of period figures.");
        }
        if (parsed.dayFirstInferred()) {
            warnings.add("Dates in \"" + col + "\" were read as day/month/year because some values have a day above 12. Check the order is right.");
        }
        LocalDate min = null;
        LocalDate max = null;
        Map<LocalDate, List<Map<String, Object>>> sparse = new java.util.TreeMap<>();
        Map<Map<String, Object>, LocalDate> rowDates = new java.util.IdentityHashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            LocalDate d = parsed.dates().get(i);
            if (d == null) continue;
            dated.add(rows.get(i));
            rowDates.put(rows.get(i), d);
            sparse.computeIfAbsent(g.start(d), k -> new ArrayList<>()).add(rows.get(i));
            if (min == null || d.isBefore(min)) min = d;
            if (max == null || d.isAfter(max)) max = d;
        }
        if (min != null) {
            for (LocalDate b = g.start(min); !b.isAfter(g.start(max)); b = g.next(b)) {
                buckets.put(b, sparse.getOrDefault(b, new ArrayList<>()));
            }
        }
        // Monthly data (a P&L by month, every date on the 1st) covers its whole last month: November dated
        // Nov 1 is all of November, not an unfinished month to compare with Oct 1.
        if (max != null && !rowDates.isEmpty() && rowDates.values().stream().allMatch(d -> d.getDayOfMonth() == 1)) {
            max = max.withDayOfMonth(max.lengthOfMonth());
        }
        return new Period(col, g, buckets, dated, warnings, min, max, rowDates);
    }

    // ---------------------------------------------------------------- kpi

    private List<MetricResult> kpi(DataTable table, ReportSpecification.Section s, List<String> cols, String unit, Period period,
                                   List<String> kpiMoney) {
        List<String> warnings = s.getWarnings();
        String revenue = blankToNull(s.getRevenueColumn());
        String cost = blankToNull(s.getCostColumn());
        boolean compare = Boolean.TRUE.equals(s.getCompare());
        if (compare && period == null) {
            warnings.add("Comparison needs a date column for the report period, so it was left out.");
            compare = false;
        }
        String agg = s.getAggregation() == null ? "SUM" : s.getAggregation().toUpperCase(Locale.ROOT);

        if (revenue != null) {
            requireColumn(table, revenue, warnings);
            if (cost != null) requireColumn(table, cost, warnings);
            checkQuality(table, revenue, warnings);
            if (cost != null) checkQuality(table, cost, warnings);
            if (cost != null) {
                long incomplete = rowsOf(table).stream()
                        .filter(r -> (analytics.toBigDecimal(r.get(revenue)) == null) != (analytics.toBigDecimal(r.get(cost)) == null)).count();
                if (incomplete > 0) warnings.add(incomplete + " row(s) have only one of the revenue and cost values. Revenue less expenses and margin use only rows with both.");
            }
        } else {
            for (String col : cols) {
                requireColumn(table, col, warnings);
                checkQuality(table, col, warnings);
            }
        }
        if (period != null && (revenue != null || compare)) warnings.addAll(period.warnings());

        java.util.function.Function<List<Map<String, Object>>, List<MetricResult>> calc = rows -> {
            DataTable sub = DataTable.builder().headers(table.getHeaders()).rows(rows).build();
            if (revenue != null) return analytics.calculateBasicMetrics(sub, revenue, cost, unit);
            List<MetricResult> out = new ArrayList<>();
            for (String col : cols) {
                List<BigDecimal> values = new ArrayList<>();
                for (Map<String, Object> row : rows) {
                    BigDecimal v = analytics.toBigDecimal(row.get(col));
                    if (v != null) values.add(v);
                }
                // The report currency only on money columns: a score or a count is shown as a plain number.
                out.add(aggregate(agg, col, values, MoneyColumns.isMoney(col, kpiMoney) ? unit : ""));
            }
            return out;
        };

        List<MetricResult> metrics;
        if (compare) {
            metrics = compareMetrics(s, period, calc, warnings, table);
        } else {
            metrics = calc.apply(rowsOf(table));
            if (revenue != null && period != null) addPeriodGrowth(metrics, period, revenue, unit, warnings);
        }
        if (revenue != null && cost != null && metrics.stream().noneMatch(m -> "Margin".equals(m.getName()))) {
            warnings.add("Margin was not calculated because total revenue is zero or negative.");
        }
        return metrics;
    }

    private List<MetricResult> compareMetrics(ReportSpecification.Section s, Period period,
                                              java.util.function.Function<List<Map<String, Object>>, List<MetricResult>> calc,
                                              List<String> warnings, DataTable table) {
        if (period.buckets().isEmpty()) {
            warnings.add("Comparison was left out because no row has a readable date.");
            return calc.apply(rowsOf(table));
        }
        Granularity g = period.granularity();
        LocalDate latest = lastKey(period);
        List<MetricResult> current = calc.apply(period.buckets().get(latest));
        s.setCurrentPeriodLabel(g.label(latest));
        LocalDate prevKey = g.previous(latest);
        if (!period.buckets().containsKey(prevKey)) {
            warnings.add("Only one " + g.word() + " of data, so there is nothing to compare with.");
            return current;
        }
        List<Map<String, Object>> prevRows = period.buckets().get(prevKey);
        LocalDate lastDate = period.max();
        LocalDate latestEnd = g.next(latest).minusDays(1);
        if (lastDate.isBefore(latestEnd)) {
            // Incomplete latest bucket: compare with the same stretch of the previous bucket.
            long months = java.time.temporal.ChronoUnit.MONTHS.between(latest, lastDate.withDayOfMonth(1));
            LocalDate monthStart = prevKey.plusMonths(months);
            LocalDate cutoff = monthStart.withDayOfMonth(Math.min(lastDate.getDayOfMonth(), monthStart.lengthOfMonth()));
            LocalDate prevEnd = g.next(prevKey).minusDays(1);
            if (cutoff.isAfter(prevEnd)) cutoff = prevEnd;
            final LocalDate limit = cutoff;
            prevRows = prevRows.stream().filter(r -> {
                LocalDate d = period.rowDates().get(r);
                return d != null && !d.isAfter(limit);
            }).toList();
            s.setCurrentPeriodLabel(rangeLabel(latest, lastDate));
            s.setPreviousPeriodLabel(rangeLabel(prevKey, cutoff));
        } else {
            s.setPreviousPeriodLabel(g.label(prevKey));
        }
        List<MetricResult> previous = calc.apply(prevRows);
        for (MetricResult m : current) {
            MetricResult p = previous.stream().filter(x -> x.getName().equals(m.getName())).findFirst().orElse(null);
            if (p == null) continue;
            m.setPreviousValue(p.getValue());
            if ("%".equals(m.getUnit())) {
                m.setChangeUnit("pts");
                if (m.getValue() != null && p.getValue() != null) m.setChange(m.getValue().subtract(p.getValue()).setScale(2, RoundingMode.HALF_UP));
            } else {
                m.setChangeUnit("%");
                m.setChange(percentChange(m.getValue(), p.getValue()));
            }
        }
        return current;
    }

    /** "Jul 1 – Aug 19, 2026", or with the year on both ends when they differ. */
    private static String rangeLabel(LocalDate from, LocalDate to) {
        DateTimeFormatter shortFmt = DateTimeFormatter.ofPattern("MMM d", Locale.US);
        if (from.getYear() == to.getYear() && from.getMonth() == to.getMonth()) {
            return shortFmt.format(from) + "\u2013" + to.getDayOfMonth() + ", " + to.getYear(); // Aug 1–19, 2026
        }
        if (from.getYear() == to.getYear()) return shortFmt.format(from) + " \u2013 " + LONG_DATE.format(to);
        return LONG_DATE.format(from) + " \u2013 " + LONG_DATE.format(to);
    }

    private void addPeriodGrowth(List<MetricResult> metrics, Period period, String revenue, String unit, List<String> warnings) {
        Granularity g = period.granularity();
        if (period.buckets().size() < 2) {
            warnings.add("Growth was not calculated because there is only one " + g.word() + " of data.");
            return;
        }
        BigDecimal first = bucketRevenue(period.buckets().values().iterator().next(), revenue);
        BigDecimal last = bucketRevenue(period.buckets().get(lastKey(period)), revenue);
        BigDecimal growth = percentChange(last, first);
        if (growth == null) {
            warnings.add("Growth was not calculated because revenue in the first " + g.word() + " is zero.");
            return;
        }
        metrics.add(MetricResult.builder().name("Growth (first to last " + g.word() + ")").value(growth).unit("%").build());
    }

    private BigDecimal bucketRevenue(List<Map<String, Object>> rows, String revenue) {
        BigDecimal sum = BigDecimal.ZERO;
        for (Map<String, Object> r : rows) {
            BigDecimal v = analytics.toBigDecimal(r.get(revenue));
            if (v != null) sum = sum.add(v);
        }
        return sum;
    }

    /** (value - previous) / |previous| x 100 to 2 dp; null when either is missing or previous is zero. */
    private static BigDecimal percentChange(BigDecimal value, BigDecimal previous) {
        if (value == null || previous == null || previous.signum() == 0) return null;
        return value.subtract(previous).multiply(HUNDRED).divide(previous.abs(), 2, RoundingMode.HALF_UP);
    }

    private static LocalDate lastKey(Period p) {
        LocalDate last = null;
        for (LocalDate k : p.buckets().keySet()) last = k;
        return last;
    }

    private MetricResult aggregate(String agg, String col, List<BigDecimal> v, String unit) {
        BigDecimal sum = v.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return switch (agg) {
            case "AVG" -> MetricResult.builder().name("Average " + col)
                    .value(v.isEmpty() ? null : sum.divide(BigDecimal.valueOf(v.size()), 2, RoundingMode.HALF_UP)).unit(unit).build();
            case "MIN" -> MetricResult.builder().name("Minimum " + col).value(v.stream().min(BigDecimal::compareTo).orElse(null)).unit(unit).build();
            case "MAX" -> MetricResult.builder().name("Maximum " + col).value(v.stream().max(BigDecimal::compareTo).orElse(null)).unit(unit).build();
            case "COUNT" -> MetricResult.builder().name("Count of " + col).value(BigDecimal.valueOf(v.size())).unit("").build();
            default -> MetricResult.builder().name("Total " + col).value(sum).unit(unit).build();
        };
    }

    // ---------------------------------------------------------------- charts and tables

    /** A chart with no groupBy: one point per row, dataPoints[0] is the x axis. */
    private void rawChart(DataTable table, ReportSpecification.Section s, List<String> cols) {
        if (cols.size() < 2) return;
        for (String c : cols) requireColumn(table, c, s.getWarnings());
        for (int i = 1; i < cols.size(); i++) checkQuality(table, cols.get(i), s.getWarnings());
        List<String> labels = new ArrayList<>();
        List<ReportSpecification.Series> series = new ArrayList<>();
        for (int i = 1; i < cols.size(); i++) {
            series.add(ReportSpecification.Series.builder().name(cols.get(i)).values(new ArrayList<>()).build());
        }
        for (Map<String, Object> row : rowsOf(table)) {
            Object x = row.get(cols.get(0));
            labels.add(x == null ? "" : x.toString());
            for (int i = 1; i < cols.size(); i++) {
                series.get(i - 1).getValues().add(analytics.toBigDecimal(row.get(cols.get(i)))); // null = missing
            }
        }
        s.setLabels(labels);
        s.setSeries(series);
    }

    private void grouped(DataTable table, ReportSpecification.Section s, Period period, boolean isTable) {
        List<String> warnings = s.getWarnings();
        String groupBy = blankToNull(s.getGroupBy());
        if (groupBy == null) {
            warnings.add("Choose a column to group by.");
            return;
        }
        String agg = s.getAggregation() == null ? "SUM" : s.getAggregation().toUpperCase(Locale.ROOT);
        boolean count = agg.equals("COUNT");
        List<String> measures = s.getMeasures() == null ? List.of() : s.getMeasures().stream().filter(m -> !isBlank(m)).toList();
        if (!count && measures.isEmpty()) {
            warnings.add("Choose at least one value column.");
            return;
        }
        requireColumn(table, groupBy, warnings);
        if (!count) {
            for (String m : measures) {
                requireColumn(table, m, warnings);
                checkQuality(table, m, warnings);
            }
        }

        Map<String, List<Map<String, Object>>> groups = new LinkedHashMap<>();
        List<Map<String, Object>> included;
        boolean byPeriod = period != null && groupBy.equals(period.column());
        if (byPeriod) {
            warnings.addAll(period.warnings());
            period.buckets().forEach((start, rows) -> groups.put(period.granularity().label(start), rows));
            included = period.datedRows();
        } else {
            included = rowsOf(table);
            for (Map<String, Object> row : included) {
                Object v = row.get(groupBy);
                String key = v == null || v.toString().isBlank() ? BLANK : v.toString().trim();
                groups.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
            }
            Integer topN = s.getTopN();
            int total = groups.size();
            boolean defaulted = !isTable && (topN == null || topN <= 0);
            if (defaulted) topN = DEFAULT_CHART_TOP_N;
            // "Other" is the rest added up, which only means something for totals and counts. For an average,
            // minimum or maximum the rest is left out instead.
            boolean fold = agg.equals("SUM") || count;
            if (topN != null && topN > 0 && total > topN && (defaulted || !fold)) {
                warnings.add("Showing the " + topN + " largest of " + total + " " + groupBy + " values; the other "
                        + (total - topN) + (fold ? " are combined in \"" + OTHER + "\"." : " are left out."));
            }
            Map<String, List<Map<String, Object>>> ordered = orderAndFold(groups, count ? null : measures.get(0), agg, topN, fold);
            groups.clear();
            groups.putAll(ordered);
        }

        List<String> seriesNames = count ? List.of("Count") : measures;
        List<ReportSpecification.Series> series = new ArrayList<>();
        for (String name : seriesNames) {
            List<BigDecimal> values = new ArrayList<>();
            String col = count ? null : name;
            for (List<Map<String, Object>> rows : groups.values()) values.add(reduce(agg, rows, col));
            series.add(ReportSpecification.Series.builder().name(name).values(values).build());
        }
        s.setLabels(new ArrayList<>(groups.keySet()));
        s.setSeries(series);
        if (isTable) {
            boolean additive = agg.equals("SUM") || count;
            List<BigDecimal> totals = new ArrayList<>();
            for (String name : seriesNames) totals.add(additive ? reduce(agg, included, count ? null : name) : null);
            s.setTotals(totals);
        }
    }

    /** Sorts category groups by the first measure (largest first, ties by label) and folds the tail into Other. */
    private Map<String, List<Map<String, Object>>> orderAndFold(Map<String, List<Map<String, Object>>> groups, String firstMeasure,
                                                               String agg, Integer topN, boolean fold) {
        Map<String, BigDecimal> keyValue = new LinkedHashMap<>();
        groups.forEach((k, rows) -> keyValue.put(k, reduce(agg, rows, firstMeasure)));
        List<String> order = new ArrayList<>(groups.keySet());
        Comparator<String> byValue = Comparator.comparing(keyValue::get, Comparator.nullsLast(Comparator.<BigDecimal>reverseOrder()));
        order.sort(byValue.thenComparing(Comparator.naturalOrder()));

        Map<String, List<Map<String, Object>>> result = new LinkedHashMap<>();
        int keep = topN != null && topN > 0 && order.size() > topN ? topN : order.size();
        for (int i = 0; i < keep; i++) result.put(order.get(i), groups.get(order.get(i)));
        if (fold && keep < order.size()) {
            List<Map<String, Object>> folded = new ArrayList<>();
            for (int i = keep; i < order.size(); i++) folded.addAll(groups.get(order.get(i)));
            result.merge(OTHER, folded, (a, b) -> { a.addAll(b); return a; });
        }
        return result;
    }

    /** One aggregate over rows. COUNT (col == null) counts rows; otherwise blank and non-numeric cells are skipped. */
    private BigDecimal reduce(String agg, List<Map<String, Object>> rows, String col) {
        if (col == null) return BigDecimal.valueOf(rows.size());
        List<BigDecimal> v = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            BigDecimal d = analytics.toBigDecimal(r.get(col));
            if (d != null) v.add(d);
        }
        return switch (agg) {
            case "AVG" -> v.isEmpty() ? null : v.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                    .divide(BigDecimal.valueOf(v.size()), 2, RoundingMode.HALF_UP);
            case "MIN" -> v.stream().min(BigDecimal::compareTo).orElse(null);
            case "MAX" -> v.stream().max(BigDecimal::compareTo).orElse(null);
            default -> v.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        };
    }

    // ---------------------------------------------------------------- warnings and helpers

    /** Reports how many cells in a numeric column were blank or not numbers, so skipped data is never silent. */
    private void checkQuality(DataTable table, String col, List<String> warnings) {
        int blank = 0, invalid = 0;
        for (Map<String, Object> row : rowsOf(table)) {
            Object raw = row.get(col);
            if (raw == null || raw.toString().isBlank()) blank++;
            else if (analytics.toBigDecimal(raw) == null) invalid++;
        }
        if (blank > 0) warnings.add(blank + " blank cell(s) in \"" + col + "\" were excluded from the calculation.");
        if (invalid > 0) warnings.add(invalid + " non-numeric cell(s) in \"" + col + "\" were excluded from the calculation.");
    }

    private void requireColumn(DataTable table, String col, List<String> warnings) {
        boolean present = rowsOf(table).stream().anyMatch(r -> r.containsKey(col));
        if (!present) warnings.add("Column \"" + col + "\" was not found in the data.");
    }

    private static List<Map<String, Object>> rowsOf(DataTable table) {
        return table.getRows() == null ? List.of() : table.getRows();
    }

    private static String blankToNull(String v) { return v == null || v.isBlank() ? null : v; }

    private static boolean isBlank(String v) { return v == null || v.isBlank(); }

    // ---------------------------------------------------------------- summary

    private String summary(ReportSpecification spec, List<ReportSpecification.Section> sections, String unit) {
        List<String> lead = new ArrayList<>();
        if (spec.getPeriodStart() != null && spec.getPeriodEnd() != null) {
            lead.add("This report covers " + LONG_DATE.format(LocalDate.parse(spec.getPeriodStart())) + " to "
                    + LONG_DATE.format(LocalDate.parse(spec.getPeriodEnd())) + ".");
        }

        // The totals sentence uses the first revenue KPI that is not in compare mode (compare mode shows one period only).
        sections.stream().filter(s -> "kpi".equals(s.getType()) && !isBlank(s.getRevenueColumn())
                        && !Boolean.TRUE.equals(s.getCompare()) && s.getMetrics() != null)
                .findFirst().ifPresent(s -> {
                    MetricResult rev = metric(s, "Total Revenue");
                    MetricResult exp = metric(s, "Total Expenses");
                    MetricResult net = metric(s, "Revenue less expenses");
                    MetricResult margin = metric(s, "Margin");
                    if (rev == null) return;
                    StringBuilder sb = new StringBuilder("Revenue was ").append(MetricFormat.format(rev.getValue(), rev.getUnit()));
                    if (exp != null && net != null) {
                        sb.append(" and expenses were ").append(MetricFormat.format(exp.getValue(), exp.getUnit()))
                                .append(", leaving ").append(MetricFormat.format(net.getValue(), net.getUnit()));
                        if (margin != null) sb.append(" (a ").append(MetricFormat.format(margin.getValue(), "%")).append(" margin)");
                    }
                    lead.add(sb.append('.').toString());
                });

        sections.stream().filter(s -> "kpi".equals(s.getType()) && Boolean.TRUE.equals(s.getCompare())
                        && !isBlank(s.getRevenueColumn()) && s.getCurrentPeriodLabel() != null && s.getMetrics() != null)
                .findFirst().ifPresent(s -> {
                    MetricResult rev = metric(s, "Total Revenue");
                    if (rev == null) return;
                    // "Revenue for Aug 2026 was $1,500, up 50% from $1,000 in Jul 2026."
                    // "Revenue for Aug 1–28, 2026 was $28,742.70, up 5% from $27,374 for Jul 1–28, 2026."
                    StringBuilder sb = new StringBuilder("Revenue for ").append(s.getCurrentPeriodLabel()).append(" was ")
                            .append(MetricFormat.format(rev.getValue(), rev.getUnit()));
                    String prev = s.getPreviousPeriodLabel();
                    String when = prev == null ? null : (isDateRange(prev) ? " for " : " in ") + prev;
                    String before = rev.getPreviousValue() == null ? "" : MetricFormat.format(rev.getPreviousValue(), rev.getUnit());
                    if (prev == null) {
                        sb.append(", with no earlier period to compare with");
                    } else if (rev.getChange() == null) {
                        sb.append(", compared with ").append(before).append(when);
                    } else if (rev.getChange().signum() == 0) {
                        sb.append(", the same as").append(when);
                    } else {
                        sb.append(rev.getChange().signum() > 0 ? ", up " : ", down ")
                                .append(MetricFormat.format(rev.getChange().abs(), "%")).append(" from ")
                                .append(before.isEmpty() ? prev : before + when);
                    }
                    lead.add(sb.append('.').toString());
                });

        List<String> paragraphs = new ArrayList<>();
        if (!lead.isEmpty()) paragraphs.add(String.join(" ", lead));
        String top = topCategorySentence(spec, sections, unit);
        if (top != null) paragraphs.add(top);
        return String.join("\n\n", paragraphs);
    }

    private String topCategorySentence(ReportSpecification spec, List<ReportSpecification.Section> sections, String unit) {
        for (ReportSpecification.Section s : sections) {
            boolean grouped = ("chart".equals(s.getType()) || "table".equals(s.getType())) && !isBlank(s.getGroupBy());
            if (!grouped || s.getGroupBy().equals(spec.getPeriodColumn())) continue;
            String agg = s.getAggregation() == null ? "SUM" : s.getAggregation().toUpperCase(Locale.ROOT);
            boolean average = agg.equals("AVG") || agg.equals("AVERAGE");
            if ((!agg.equals("SUM") && !average) || s.getLabels() == null || s.getLabels().isEmpty() || s.getSeries() == null || s.getSeries().isEmpty()) continue;
            List<BigDecimal> values = s.getSeries().get(0).getValues();
            BigDecimal total = values.stream().filter(v -> v != null).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal topValue = values.get(0);
            if (topValue == null || total.signum() <= 0 || topValue.signum() < 0) continue;
            String measure = s.getSeries().get(0).getName();
            String span = spanOf(spec);
            List<String> kpiMoney = HtmlReportRenderer.kpiMoneyColumns(spec);
            String shown = MetricFormat.format(topValue, MoneyColumns.isMoney(measure, kpiMoney) ? unit : "");
            if (!MoneyColumns.isAdditive(measure, kpiMoney) || average) {
                // A score, a rate or an average: name the highest, but a share of the sum would mean nothing.
                boolean sayAverage = average && MoneyColumns.isAdditive(measure, kpiMoney);
                return s.getLabels().get(0) + " had the highest " + (sayAverage ? "average " : "") + measure + span + ", at " + shown + ".";
            }
            BigDecimal share = topValue.multiply(HUNDRED).divide(total, 1, RoundingMode.HALF_UP);
            return s.getLabels().get(0) + " was the largest " + inSentence(s.getGroupBy()) + span + ", at "
                    + shown + " (" + MetricFormat.format(share, "%") + " of the total).";
        }
        return null;
    }

    /**
     * " over Jan–Nov 2026" when the report spans more than one month, so a full-range total is not read as the
     * latest month's figure that the sentence before it gives.
     */
    private static String spanOf(ReportSpecification spec) {
        if (spec.getPeriodStart() == null || spec.getPeriodEnd() == null) return "";
        LocalDate a = LocalDate.parse(spec.getPeriodStart()), b = LocalDate.parse(spec.getPeriodEnd());
        if (a.getYear() == b.getYear() && a.getMonth() == b.getMonth()) return "";
        String label = ReportTitle.label(spec.getPeriodStart(), spec.getPeriodEnd());
        return label == null || label.isBlank() ? "" : " over " + label;
    }

    /** A column name inside a sentence: "Region" becomes "region", but an acronym such as "SKU" stays as written. */
    static String inSentence(String name) {
        String n = name.trim();
        boolean acronym = n.length() > 1 && n.equals(n.toUpperCase(Locale.ROOT)) && n.chars().anyMatch(Character::isLetter);
        return acronym ? n : n.toLowerCase(Locale.ROOT);
    }

    /** A day range such as "Aug 1–28, 2026", as opposed to a whole period such as "Aug 2026" or "Q3 2026". */
    private static boolean isDateRange(String label) { return label.contains(","); }

    private static MetricResult metric(ReportSpecification.Section s, String name) {
        return s.getMetrics().stream().filter(m -> name.equals(m.getName())).findFirst().orElse(null);
    }
}
