package com.sheetreport.report;

import com.sheetreport.analytics.AnalyticsService;
import com.sheetreport.analytics.MetricResult;
import com.sheetreport.common.DataTable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Fills a report specification with values computed deterministically from a dataset.
 * Every metric comes from a column the user chose explicitly; nothing is inferred from column order.
 */
@Service
public class ReportComposer {

    private final AnalyticsService analytics;

    public ReportComposer(AnalyticsService analytics) {
        this.analytics = analytics;
    }

    public ReportSpecification compose(ReportSpecification spec, DataTable table) {
        String unit = spec.getCurrency() == null ? "" : spec.getCurrency().trim();
        List<MetricResult> allMetrics = new ArrayList<>();
        List<ReportSpecification.Section> sections = spec.getSections() == null ? List.of() : spec.getSections();

        for (ReportSpecification.Section s : sections) {
            List<String> cols = s.getDataPoints() == null ? List.of() : s.getDataPoints();
            s.setWarnings(new ArrayList<>());
            switch (s.getType() == null ? "" : s.getType()) {
                case "kpi" -> {
                    s.setMetrics(kpi(table, s, cols, unit));
                    allMetrics.addAll(s.getMetrics());
                }
                case "chart" -> chart(table, s, cols);
                default -> { }
            }
            if (s.getWarnings().isEmpty()) s.setWarnings(null);
        }
        for (ReportSpecification.Section s : sections) {
            if ("summary".equals(s.getType())) s.setText(summary(allMetrics));
        }
        spec.setSections(sections);
        return spec;
    }

    private List<MetricResult> kpi(DataTable table, ReportSpecification.Section s, List<String> cols, String unit) {
        List<String> warnings = s.getWarnings();
        String revenue = blankToNull(s.getRevenueColumn());
        String cost = blankToNull(s.getCostColumn());

        if (revenue != null) {
            requireColumn(table, revenue, warnings);
            if (cost != null) requireColumn(table, cost, warnings);
            checkQuality(table, revenue, warnings);
            if (cost != null) checkQuality(table, cost, warnings);
            if (cost != null) {
                long incomplete = table.getRows().stream()
                        .filter(r -> (analytics.toBigDecimal(r.get(revenue)) == null) != (analytics.toBigDecimal(r.get(cost)) == null)).count();
                if (incomplete > 0) warnings.add(incomplete + " row(s) have only one of the revenue and cost values. Revenue less expenses and margin use only rows with both.");
            }
            List<MetricResult> metrics = analytics.calculateBasicMetrics(table, revenue, cost, unit);
            boolean hasMargin = metrics.stream().anyMatch(m -> "Margin".equals(m.getName()));
            if (cost != null && !hasMargin) warnings.add("Margin was not calculated because total revenue is zero or negative.");
            if (metrics.stream().noneMatch(m -> "Growth".equals(m.getName()))) {
                warnings.add("Growth was not calculated because the first revenue value is missing, zero or negative.");
            } else {
                warnings.add("Growth compares the first and last rows of \"" + revenue + "\"; check the rows are in period order.");
            }
            return metrics;
        }

        String agg = s.getAggregation() == null ? "SUM" : s.getAggregation().toUpperCase(Locale.ROOT);
        List<MetricResult> metrics = new ArrayList<>();
        for (String col : cols) {
            requireColumn(table, col, warnings);
            checkQuality(table, col, warnings);
            List<BigDecimal> values = new ArrayList<>();
            for (Map<String, Object> row : table.getRows()) {
                BigDecimal v = analytics.toBigDecimal(row.get(col));
                if (v != null) values.add(v);
            }
            metrics.add(aggregate(agg, col, values, unit));
        }
        return metrics;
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

    private void chart(DataTable table, ReportSpecification.Section s, List<String> cols) {
        if (cols.size() < 2) return;
        for (String c : cols) requireColumn(table, c, s.getWarnings());
        for (int i = 1; i < cols.size(); i++) checkQuality(table, cols.get(i), s.getWarnings());
        List<String> labels = new ArrayList<>();
        List<ReportSpecification.Series> series = new ArrayList<>();
        for (int i = 1; i < cols.size(); i++) {
            series.add(ReportSpecification.Series.builder().name(cols.get(i)).values(new ArrayList<>()).build());
        }
        for (Map<String, Object> row : table.getRows()) {
            Object x = row.get(cols.get(0));
            labels.add(x == null ? "" : x.toString());
            for (int i = 1; i < cols.size(); i++) {
                series.get(i - 1).getValues().add(analytics.toBigDecimal(row.get(cols.get(i)))); // null = missing
            }
        }
        s.setLabels(labels);
        s.setSeries(series);
    }

    /** Reports how many cells in a numeric column were blank or not numbers, so skipped data is never silent. */
    private void checkQuality(DataTable table, String col, List<String> warnings) {
        int blank = 0, invalid = 0;
        for (Map<String, Object> row : table.getRows()) {
            Object raw = row.get(col);
            if (raw == null || raw.toString().isBlank()) blank++;
            else if (analytics.toBigDecimal(raw) == null) invalid++;
        }
        if (blank > 0) warnings.add(blank + " blank cell(s) in \"" + col + "\" were excluded from the calculation.");
        if (invalid > 0) warnings.add(invalid + " non-numeric cell(s) in \"" + col + "\" were excluded from the calculation.");
    }

    private void requireColumn(DataTable table, String col, List<String> warnings) {
        boolean present = table.getRows().stream().anyMatch(r -> r.containsKey(col));
        if (!present) warnings.add("Column \"" + col + "\" was not found in the data.");
    }

    private static String blankToNull(String v) { return v == null || v.isBlank() ? null : v; }

    private String summary(List<MetricResult> metrics) {
        if (metrics.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (MetricResult m : metrics) {
            sb.append(m.getName()).append(": ");
            if (m.getValue() == null) sb.append("n/a");
            else sb.append(m.getValue().stripTrailingZeros().toPlainString());
            if (m.getUnit() != null && !m.getUnit().isEmpty() && m.getValue() != null) sb.append(' ').append(m.getUnit());
            sb.append('\n');
        }
        return sb.toString().trim();
    }
}
