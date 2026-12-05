package com.sheetreport.analytics;

import com.sheetreport.profiling.model.ColumnProfile;
import com.sheetreport.profiling.model.DataType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class AnalyticsServiceChartRecommendationTest {

    @Test
    public void testRecommendCharts() {
        AnalyticsService service = new AnalyticsService();

        List<ColumnProfile> profiles = List.of(
                ColumnProfile.builder()
                        .columnName("Date")
                        .dataType(DataType.DATE)
                        .isDimension(true)
                        .isMeasure(false)
                        .suggestedBusinessMeaning("dates")
                        .build(),
                ColumnProfile.builder()
                        .columnName("Category")
                        .dataType(DataType.TEXT)
                        .isDimension(true)
                        .isMeasure(false)
                        .suggestedBusinessMeaning("dimension")
                        .build(),
                ColumnProfile.builder()
                        .columnName("Revenue")
                        .dataType(DataType.CURRENCY)
                        .isDimension(false)
                        .isMeasure(true)
                        .suggestedBusinessMeaning("revenue")
                        .build(),
                ColumnProfile.builder()
                        .columnName("Expenses")
                        .dataType(DataType.CURRENCY)
                        .isDimension(false)
                        .isMeasure(true)
                        .suggestedBusinessMeaning("expenses")
                        .build()
        );

        List<AnalyticsService.ChartRecommendation> recommendations = service.recommendCharts(profiles);

        assertFalse(recommendations.isEmpty());
        assertTrue(recommendations.stream().anyMatch(r -> "LINE".equals(r.getChartType())));
        assertTrue(recommendations.stream().anyMatch(r -> "BAR".equals(r.getChartType())));
    }
}
