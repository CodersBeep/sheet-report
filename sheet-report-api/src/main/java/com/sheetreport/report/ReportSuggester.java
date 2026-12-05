package com.sheetreport.report;

import com.sheetreport.report.SuggestionModels.*;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/** Turns a confirmed column mapping into a sensible report specification. Pure and deterministic. */
@Component
public class ReportSuggester {

    public static final String OVERVIEW = "overview";
    public static final String MONTHLY_PNL = "monthly-pnl";
    public static final String SALES_BREAKDOWN = "sales-breakdown";

    private static final String REVENUE = "Revenue / Sales";
    private static final String COST = "Cost / Expense";
    private static final String PROFIT = "Profit / Margin";
    private static final String DATE_MEANING = "Transaction Date";
    private static final String ORDER_ID = "Order / Invoice ID";
    private static final String STATUS = "Status / Stage";
    /** Names that mark the headline number of a file when no column is mapped as revenue. */
    private static final java.util.regex.Pattern HEADLINE = java.util.regex.Pattern.compile(
            "(?i)\\b(total|amount|revenue|sales|net|score|value|grand total|sum)\\b");
    /** A year column (2023, FY2024) is a label, never an amount to add up. */
    private static final java.util.regex.Pattern YEAR = java.util.regex.Pattern.compile("(?i)^\\s*(fiscal |financial )?(year|yr|fy)\\s*$");
    private static final List<String> CATEGORY_PRIORITY = List.of(
            "Customer ID / Name", "Product ID / Name", "Category / Sub-category", "Region / Country / Location");

    private static final List<TemplateInfo> TEMPLATES = List.of(
            new TemplateInfo(OVERVIEW, "Business overview",
                    "Headline numbers, the trend over time, and your biggest customers or products."),
            new TemplateInfo(MONTHLY_PNL, "Monthly P&L snapshot",
                    "This month against last month, plus a month-by-month table."),
            new TemplateInfo(SALES_BREAKDOWN, "Sales breakdown",
                    "Where revenue comes from, by customer, product or region."));

    public List<TemplateInfo> templates() { return TEMPLATES; }

    public boolean isKnownTemplate(String id) { return TEMPLATES.stream().anyMatch(t -> t.id().equals(id)); }

    public SuggestedReport suggest(String templateId, List<ColumnInfo> input) {
        String template = templateId == null || templateId.isBlank() ? OVERVIEW : templateId;
        if (!isKnownTemplate(template)) throw new IllegalArgumentException("Unknown template: " + template);
        List<ColumnInfo> cols = input == null ? List.of()
                : input.stream().filter(c -> c != null && c.columnName() != null && !c.columnName().isBlank()).toList();
        if (cols.isEmpty()) throw new IllegalArgumentException("Choose at least one column to build a report from.");

        String period = findPeriod(cols).map(ColumnInfo::columnName).orElse(null);
        ColumnInfo revenue = findRevenue(cols);
        ColumnInfo cost = findCost(cols, revenue);
        List<ColumnInfo> categories = findCategories(cols, period);
        boolean hasPeriod = period != null;
        List<String> measures = new ArrayList<>();
        if (revenue != null) measures.add(revenue.columnName());
        if (cost != null) measures.add(cost.columnName());

        List<SuggestedSection> sections = new ArrayList<>();
        String title;
        switch (template) {
            case MONTHLY_PNL -> {
                title = "Monthly P&L";
                if (hasPeriod) {
                    addKpi(sections, revenue, cost, true);
                    if (revenue != null) sections.add(grouped("table", "Month by month", null, period, measures, null));
                } else {
                    overviewBody(sections, revenue, cost, measures, categories, null);
                }
                sections.add(summary());
                sections.add(notes());
            }
            case SALES_BREAKDOWN -> {
                title = "Sales breakdown";
                addKpi(sections, revenue, cost, false);
                if (revenue != null && !categories.isEmpty()) {
                    ColumnInfo best = categories.get(0);
                    sections.add(grouped("table", label(revenue) + " by " + lower(best), null, best.columnName(),
                            List.of(revenue.columnName()), 10));
                    if (categories.size() > 1) {
                        ColumnInfo second = categories.get(1);
                        sections.add(grouped("chart", label(revenue) + " by " + lower(second), "bar", second.columnName(),
                                List.of(revenue.columnName()), 8));
                    }
                }
                sections.add(summary());
            }
            default -> {
                title = "Business overview";
                overviewBody(sections, revenue, cost, measures, categories, period);
                sections.add(summary());
                sections.add(notes());
            }
        }
        return new SuggestedReport(title, "default", period, hasPeriod ? "MONTH" : null, sections);
    }

    private void overviewBody(List<SuggestedSection> sections, ColumnInfo revenue, ColumnInfo cost, List<String> measures,
                              List<ColumnInfo> categories, String period) {
        addKpi(sections, revenue, cost, period != null);
        if (revenue == null) return;
        if (period != null) {
            String t = cost == null ? label(revenue) + " by month" : label(revenue) + " and " + lower(cost) + " by month";
            sections.add(grouped("chart", t, "line", period, measures, null));
        }
        if (!categories.isEmpty()) {
            ColumnInfo best = categories.get(0);
            sections.add(grouped("chart", label(revenue) + " by " + lower(best), "bar", best.columnName(),
                    List.of(revenue.columnName()), 8));
        }
    }

    /** KPI over the revenue column when it is a real revenue column, otherwise over the first usable measure. */
    private void addKpi(List<SuggestedSection> sections, ColumnInfo revenue, ColumnInfo cost, boolean compare) {
        if (revenue == null) return;
        boolean isRevenue = is(revenue, REVENUE);
        sections.add(new SuggestedSection("kpi", "Key numbers",
                isRevenue ? null : List.of(revenue.columnName()), null,
                isRevenue ? revenue.columnName() : null, isRevenue && cost != null ? cost.columnName() : null,
                isRevenue ? null : aggregation(revenue), compare ? Boolean.TRUE : null, null, null, null, null));
    }

    private SuggestedSection grouped(String type, String title, String chartType, String groupBy, List<String> measures, Integer topN) {
        return new SuggestedSection(type, title, null, chartType, null, null, additive(measures.get(0)) ? "SUM" : "AVG",
                null, groupBy, List.copyOf(measures), topN, null);
    }

    /** Money and counts are added up; scores, rates and indexes are averaged. */
    private static String aggregation(ColumnInfo c) { return isMoney(c) || additive(c.columnName()) ? "SUM" : "AVG"; }

    private static boolean additive(String name) { return MoneyColumns.isAdditive(name, List.of()); }

    private SuggestedSection summary() {
        return new SuggestedSection("summary", "Summary", null, null, null, null, null, null, null, null, null, null);
    }

    private SuggestedSection notes() {
        return new SuggestedSection("notes", "Notes", null, null, null, null, null, null, null, null, null, "");
    }

    // ---- column analysis ---------------------------------------------------------------------------

    private static boolean is(ColumnInfo c, String meaning) { return meaning.equals(c.businessMeaning()); }
    private static boolean isValue(ColumnInfo c) { return "VALUE".equalsIgnoreCase(c.role()); }
    private static boolean isCategory(ColumnInfo c) { return "CATEGORY".equalsIgnoreCase(c.role()); }
    private static boolean isDate(ColumnInfo c) { return "DATE".equalsIgnoreCase(c.dataType()); }
    private static boolean isText(ColumnInfo c) { return "TEXT".equalsIgnoreCase(c.dataType()); }

    /** Money = Revenue, Cost or Profit meaning, or CURRENCY data type. Everything else is non-money. */
    static boolean isMoney(ColumnInfo c) {
        return is(c, REVENUE) || is(c, COST) || is(c, PROFIT) || "CURRENCY".equalsIgnoreCase(c.dataType());
    }

    private static Optional<ColumnInfo> findPeriod(List<ColumnInfo> cols) {
        return cols.stream().filter(c -> is(c, DATE_MEANING)).findFirst()
                .or(() -> cols.stream().filter(ReportSuggester::isDate).findFirst());
    }

    /** The headline measure: revenue, then a money column, then one named like a total, then any value column. Never a year. */
    private static ColumnInfo findRevenue(List<ColumnInfo> cols) {
        List<ColumnInfo> values = cols.stream().filter(c -> isValue(c) && !YEAR.matcher(c.columnName()).matches()).toList();
        return values.stream().filter(c -> is(c, REVENUE)).findFirst()
                .or(() -> values.stream().filter(ReportSuggester::isMoney).findFirst())
                .or(() -> values.stream().filter(c -> HEADLINE.matcher(c.columnName()).find()).findFirst())
                .or(() -> values.stream().findFirst())
                .orElse(null);
    }

    /** Cost is only used alongside a measure of the same kind, so money and non-money never mix. */
    private static ColumnInfo findCost(List<ColumnInfo> cols, ColumnInfo revenue) {
        if (revenue == null) return null;
        return cols.stream().filter(c -> isValue(c) && is(c, COST) && !Objects.equals(c.columnName(), revenue.columnName())
                && isMoney(c) == isMoney(revenue)).findFirst().orElse(null);
    }

    /** Breakdown categories, best first. Never invoice or order IDs, statuses, dates or the period column. */
    private static List<ColumnInfo> findCategories(List<ColumnInfo> cols, String period) {
        List<ColumnInfo> usable = cols.stream()
                .filter(c -> !c.columnName().equals(period) && !is(c, ORDER_ID) && !is(c, STATUS) && !is(c, DATE_MEANING)
                        && !isDate(c) && !isValue(c)).toList();
        List<ColumnInfo> out = new ArrayList<>();
        for (String meaning : CATEGORY_PRIORITY) usable.stream().filter(c -> is(c, meaning)).forEach(out::add);
        usable.stream().filter(c -> isCategory(c) && isText(c) && !out.contains(c)).forEach(out::add);
        return out;
    }

    private static String label(ColumnInfo revenue) { return is(revenue, REVENUE) ? "Revenue" : revenue.columnName().trim(); }

    private static String lower(ColumnInfo c) { return c.columnName().trim().toLowerCase(Locale.ROOT); }
}
