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

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Section {
        private String type; // kpi, chart, summary
        private String title;
        private List<String> dataPoints; // could be column names or metric IDs
        private String chartType; // if type is chart

        // KPI configuration, always an explicit user choice (never inferred from column order).
        private String revenueColumn; // when set, produces total / margin / growth metrics
        private String costColumn; // optional; enables revenue-less-costs and margin
        private String aggregation; // SUM (default), AVG, MIN, MAX, COUNT for plain column KPIs

        // Computed by ReportComposer from the dataset; never calculated by the client or an LLM.
        private List<com.sheetreport.analytics.MetricResult> metrics; // kpi
        private List<String> labels; // chart x-axis categories
        private List<Series> series; // chart y-axis series
        private String text; // summary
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
