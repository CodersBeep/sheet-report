package com.sheetreport.report;

import java.util.List;

/** Request and response shapes for report suggestions. JSON names follow docs/phase1-report-contract.md. */
public final class SuggestionModels {
    private SuggestionModels() { }

    public record TemplateInfo(String id, String name, String description) { }

    /** One confirmed column. dataType: TEXT, NUMBER, CURRENCY, DATE. role: CATEGORY, VALUE. */
    public record ColumnInfo(String columnName, String dataType, String role, String businessMeaning) { }

    public record SuggestRequest(String templateId, List<ColumnInfo> columns) { }

    /** A report specification with configuration only (never computed fields). Null fields are omitted from JSON. */
    public record SuggestedReport(String title, String theme, String periodColumn, String granularity,
                                  List<SuggestedSection> sections) { }

    public record SuggestedSection(String type, String title, List<String> dataPoints, String chartType,
                                   String revenueColumn, String costColumn, String aggregation, Boolean compare,
                                   String groupBy, List<String> measures, Integer topN, String text) { }
}
