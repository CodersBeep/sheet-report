package com.sheetreport.report;

import com.sheetreport.branding.BrandingConfig;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReportSpecification {
    private String title;
    private String theme;
    private String currency; // ISO code or symbol chosen by the user; blank = no unit shown
    private BrandingConfig branding;
    private List<Section> sections;

    // Reporting period (see docs/phase1-report-contract.md). Optional: without it there is no period maths.
    private String periodColumn; // a date column; defines the report's date range and time buckets
    private String granularity; // MONTH (default), QUARTER, YEAR
    // Computed: first and last parseable date in periodColumn, ISO yyyy-MM-dd.
    private String periodStart;
    private String periodEnd;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Section {
        private String type; // kpi, chart, table, summary, notes
        private String title;
        private List<String> dataPoints; // could be column names or metric IDs
        private String chartType; // if type is chart

        // KPI configuration, always an explicit user choice (never inferred from column order).
        private String revenueColumn; // when set, produces total / margin / growth metrics
        private String costColumn; // optional; enables revenue-less-costs and margin
        private String aggregation; // SUM (default), AVG, MIN, MAX, COUNT (KPI column aggregates, chart and table values)
        private Boolean compare; // kpi: show the latest period vs the one before (needs the report's periodColumn)

        // Grouped chart / table configuration. groupBy = a category column or the period column.
        private String groupBy;
        private List<String> measures; // value columns to aggregate per group
        private Integer topN; // category grouping: keep the N largest groups, fold the rest into 'Other'

        // Computed by ReportComposer from the dataset; never calculated by the client or an LLM.
        private List<com.sheetreport.analytics.MetricResult> metrics; // kpi
        private List<String> labels; // chart x-axis categories
        private List<Series> series; // chart y-axis series
        private String text; // summary: computed sentences. notes: the user's own text (never computed)
        private String currentPeriodLabel; // kpi with compare, e.g. 'Aug 2026'
        private String previousPeriodLabel; // e.g. 'Jul 2026'
        private List<java.math.BigDecimal> totals; // table: one total per series (SUM/COUNT only)
        private List<String> warnings; // data-quality notes, e.g. cells skipped as non-numeric
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Series {
        private String name;
        private List<java.math.BigDecimal> values;
    }
}
