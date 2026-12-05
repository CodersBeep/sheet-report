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
    }
}
