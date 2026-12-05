package com.sheetreport.analytics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sheetreport.common.DataTable;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

public class AnalyticsServiceTest {

    @Test
    public void testArchitectureExampleMetrics() {
        AnalyticsService service = new AnalyticsService();

        List<Map<String, Object>> rows = new ArrayList<>();
        rows.add(Map.of("Month", "Jan", "Revenue", 80000, "Expenses", 50000));
        rows.add(Map.of("Month", "Feb", "Revenue", 95000, "Expenses", 55000));
        rows.add(Map.of("Month", "Mar", "Revenue", 120000, "Expenses", 65000));
        rows.add(Map.of("Month", "Apr", "Revenue", 150000, "Expenses", 75000));
        rows.add(Map.of("Month", "May", "Revenue", 180000, "Expenses", 90000));
        rows.add(Map.of("Month", "Jun", "Revenue", 220000, "Expenses", 110000));

        DataTable table = DataTable.builder()
                .headers(List.of("Month", "Revenue", "Expenses"))
                .rows(rows)
                .build();

        List<MetricResult> results = service.calculateBasicMetrics(table, "Revenue", "Expenses");

        MetricResult revenue = findMetric(results, "Total Revenue");
        MetricResult netProfit = findMetric(results, "Revenue less expenses");
        MetricResult margin = findMetric(results, "Margin");

        assertEquals(0, new BigDecimal("845000").compareTo(revenue.getValue()));
        assertEquals(0, new BigDecimal("400000").compareTo(netProfit.getValue()));
        assertEquals(0, new BigDecimal("47.34").compareTo(margin.getValue()));
        assertTrue(results.stream().noneMatch(m -> m.getName().startsWith("Growth")), "row-order growth must not be produced");
        assertEquals(4, results.size());
    }

    private MetricResult findMetric(List<MetricResult> results, String name) {
        return results.stream()
                .filter(m -> m.getName().equals(name))
                .findFirst()
                .orElseThrow();
    }
}
