package com.sheetreport.analytics;

import com.sheetreport.profiling.model.ColumnProfile;
import com.sheetreport.profiling.model.DataType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class AnalyticsService {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChartRecommendation {
        private String chartType; // e.g. LINE, BAR, PIE, SCATTER
        private String reason;
        private String xAxisColumn;
        private List<String> yAxisColumns;
    }

    public List<MetricResult> calculateBasicMetrics(com.sheetreport.common.DataTable table, String revenueCol, String expenseCol) {
        List<MetricResult> results = new ArrayList<>();

        java.math.BigDecimal totalRevenue = java.math.BigDecimal.ZERO;
        java.math.BigDecimal totalExpenses = java.math.BigDecimal.ZERO;

        java.math.BigDecimal firstRevenue = null;
        java.math.BigDecimal lastRevenue = null;

        for (java.util.Map<String, Object> row : table.getRows()) {
            java.math.BigDecimal rev = toBigDecimal(row.get(revenueCol));
            java.math.BigDecimal exp = toBigDecimal(row.get(expenseCol));

            if (rev != null) {
                totalRevenue = totalRevenue.add(rev);
                if (firstRevenue == null) firstRevenue = rev;
                lastRevenue = rev;
            }
            if (exp != null) {
                totalExpenses = totalExpenses.add(exp);
            }
        }

        java.math.BigDecimal netProfit = totalRevenue.subtract(totalExpenses);

        results.add(MetricResult.builder().name("Total Revenue").value(totalRevenue).unit("INR").build());
        results.add(MetricResult.builder().name("Total Expenses").value(totalExpenses).unit("INR").build());
        results.add(MetricResult.builder().name("Net Profit").value(netProfit).unit("INR").build());

        if (totalRevenue.compareTo(java.math.BigDecimal.ZERO) > 0) {
            java.math.BigDecimal margin = netProfit.multiply(new java.math.BigDecimal("100"))
                    .divide(totalRevenue, 2, java.math.RoundingMode.HALF_UP);
            results.add(MetricResult.builder().name("Margin").value(margin).unit("%").build());
        }

        if (firstRevenue != null && firstRevenue.compareTo(java.math.BigDecimal.ZERO) > 0) {
            java.math.BigDecimal growth = lastRevenue.subtract(firstRevenue)
                    .multiply(new java.math.BigDecimal("100"))
                    .divide(firstRevenue, 2, java.math.RoundingMode.HALF_UP);
            results.add(MetricResult.builder().name("Growth").value(growth).unit("%").build());
        }

        return results;
    }

    public List<ChartRecommendation> recommendCharts(List<ColumnProfile> profiles) {
        List<ChartRecommendation> recommendations = new ArrayList<>();

        List<String> dateColumns = profiles.stream()
                .filter(p -> p.getDataType() == DataType.DATE || "dates".equals(p.getSuggestedBusinessMeaning()))
                .map(ColumnProfile::getColumnName)
                .toList();

        List<String> dimensionColumns = profiles.stream()
                .filter(ColumnProfile::isDimension)
                .map(ColumnProfile::getColumnName)
                .toList();

        List<String> measureColumns = profiles.stream()
                .filter(ColumnProfile::isMeasure)
                .map(ColumnProfile::getColumnName)
                .toList();

        // If we have date columns and measure columns -> LINE chart for trends over time
        if (!dateColumns.isEmpty() && !measureColumns.isEmpty()) {
            recommendations.add(ChartRecommendation.builder()
                    .chartType("LINE")
                    .reason("Time-series data detected with numerical measures; ideal for showing trends over time.")
                    .xAxisColumn(dateColumns.get(0))
                    .yAxisColumns(measureColumns)
                    .build());
        }

        // If we have categorical dimensions and measure columns -> BAR chart for comparison
        if (!dimensionColumns.isEmpty() && !measureColumns.isEmpty()) {
            recommendations.add(ChartRecommendation.builder()
                    .chartType("BAR")
                    .reason("Categorical dimensions and numerical measures detected; ideal for category comparisons.")
                    .xAxisColumn(dimensionColumns.get(0))
                    .yAxisColumns(measureColumns)
                    .build());
        }

        // If we have multiple measures -> SCATTER chart for correlation
        if (measureColumns.size() >= 2) {
            recommendations.add(ChartRecommendation.builder()
                    .chartType("SCATTER")
                    .reason("Multiple numerical measures detected; ideal for analyzing correlation.")
                    .xAxisColumn(measureColumns.get(0))
                    .yAxisColumns(List.of(measureColumns.get(1)))
                    .build());
        }

        return recommendations;
    }

    private java.math.BigDecimal toBigDecimal(Object value) {
        if (value == null) return null;
        if (value instanceof java.math.BigDecimal) return (java.math.BigDecimal) value;
        if (value instanceof Number) return new java.math.BigDecimal(value.toString());
        try {
            return new java.math.BigDecimal(value.toString().replaceAll("[^0-9.-]", ""));
        } catch (Exception e) {
            return null;
        }
    }
}
