package com.sheetreport.report;

import com.sheetreport.analytics.AnalyticsService;
import com.sheetreport.common.DataTable;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ReportComposerTest {

    private DataTable archExample() {
        long[][] d = {{80000, 50000}, {95000, 55000}, {120000, 65000}, {150000, 75000}, {180000, 90000}, {220000, 110000}};
        String[] m = {"Jan", "Feb", "Mar", "Apr", "May", "Jun"};
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            rows.add(new LinkedHashMap<>(Map.of("Date", "2026-0" + (i + 1) + "-15", "Month", m[i], "Revenue", d[i][0], "Expenses", d[i][1])));
        }
        return DataTable.builder().rows(rows).build();
    }

    @Test
    void matchesArchitectureExampleKpisAndChart() {
        var spec = ReportSpecification.builder().title("T").currency("INR").periodColumn("Date").sections(List.of(
                ReportSpecification.Section.builder().type("kpi").title("K").revenueColumn("Revenue").costColumn("Expenses").build(),
                ReportSpecification.Section.builder().type("chart").title("C").chartType("line").dataPoints(List.of("Month", "Revenue", "Expenses")).build(),
                ReportSpecification.Section.builder().type("summary").title("S").build())).build();

        var out = new ReportComposer(new AnalyticsService()).compose(spec, archExample());

        var metrics = out.getSections().get(0).getMetrics();
        assertEquals(0, new BigDecimal("845000").compareTo(metrics.get(0).getValue()));
        assertEquals(0, new BigDecimal("400000").compareTo(metrics.get(2).getValue()));
        assertEquals(0, new BigDecimal("47.34").compareTo(metrics.get(3).getValue()));
        assertEquals("Growth (first to last month)", metrics.get(4).getName());
        assertEquals(0, new BigDecimal("175.00").compareTo(metrics.get(4).getValue()));
        assertEquals("2026-01-15", out.getPeriodStart());
        assertEquals("2026-06-15", out.getPeriodEnd());

        var chart = out.getSections().get(1);
        assertEquals(List.of("Jan", "Feb", "Mar", "Apr", "May", "Jun"), chart.getLabels());
        assertEquals(2, chart.getSeries().size());
        assertTrue(out.getSections().get(2).getText().contains("400,000 (a 47.34% margin)"));

        String html = new ReportService().toHtml(out);
        assertTrue(html.contains("845,000"));
        assertTrue(html.contains("<svg"));
    }

    private DataTable rows(Object... pairs) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < pairs.length; i += 2) rows.add(new LinkedHashMap<>(Map.of("Period", "P" + i, "Amount", pairs[i], "Cost", pairs[i + 1])));
        return DataTable.builder().rows(rows).build();
    }

    private ReportSpecification kpi(ReportSpecification.Section.SectionBuilder b) {
        return ReportSpecification.builder().title("T").sections(List.of(b.type("kpi").title("K").build())).build();
    }

    @Test
    void columnOrderNeverDecidesRevenueVersusCost() {
        // Cost chosen as "revenue" column explicitly: the result follows the choice, not the order or names.
        var out = new ReportComposer(new AnalyticsService()).compose(
                kpi(ReportSpecification.Section.builder().revenueColumn("Cost").costColumn("Amount")), rows(100, 40, 200, 80));
        assertEquals(0, new BigDecimal("120").compareTo(out.getSections().get(0).getMetrics().get(0).getValue()));
    }

    @Test
    void noCurrencyShowsNoUnit() {
        var out = new ReportComposer(new AnalyticsService()).compose(
                kpi(ReportSpecification.Section.builder().revenueColumn("Amount")), rows(100, 40));
        assertEquals("", out.getSections().get(0).getMetrics().get(0).getUnit());
    }

    @Test
    void plainAggregationsAndSkippedCellWarnings() {
        var out = new ReportComposer(new AnalyticsService()).compose(
                kpi(ReportSpecification.Section.builder().dataPoints(List.of("Amount")).aggregation("AVG")),
                rows("10", 1, "N/A", 1, "", 1, "(20)", 1));
        var sec = out.getSections().get(0);
        assertEquals(0, new BigDecimal("-5").compareTo(sec.getMetrics().get(0).getValue())); // (10 + -20) / 2
        assertTrue(sec.getWarnings().stream().anyMatch(w -> w.contains("1 non-numeric")));
        assertTrue(sec.getWarnings().stream().anyMatch(w -> w.contains("1 blank")));
    }

    @Test
    void missingColumnIsReportedNotSilentlyZero() {
        var out = new ReportComposer(new AnalyticsService()).compose(
                kpi(ReportSpecification.Section.builder().revenueColumn("Nope")), rows(1, 1));
        assertTrue(out.getSections().get(0).getWarnings().stream().anyMatch(w -> w.contains("not found")));
    }

    @Test
    void parsesCurrencyAndRejectsText() {
        var a = new AnalyticsService();
        assertEquals(0, new BigDecimal("1234.5").compareTo(a.toBigDecimal("₹1,234.50")));
        assertEquals(0, new BigDecimal("-500").compareTo(a.toBigDecimal("(500)")));
        assertEquals(0, new BigDecimal("12").compareTo(a.toBigDecimal("12%")));
        assertNull(a.toBigDecimal("12-34"));
        assertNull(a.toBigDecimal("abc"));
        assertNull(a.toBigDecimal(" "));
    }

    @Test
    void missingCostIsNotTreatedAsZeroInProfitOrMargin() {
        var out = new ReportComposer(new AnalyticsService()).compose(
                kpi(ReportSpecification.Section.builder().revenueColumn("Amount").costColumn("Cost")), rows(100, 40, 100, "N/A"));
        var sec = out.getSections().get(0);
        assertEquals(0, new BigDecimal("200").compareTo(sec.getMetrics().get(0).getValue())); // total revenue: all rows
        assertEquals(0, new BigDecimal("60").compareTo(sec.getMetrics().get(2).getValue()));  // 100 - 40, complete rows only
        assertEquals(0, new BigDecimal("60.00").compareTo(sec.getMetrics().get(3).getValue())); // margin 60/100
        assertTrue(sec.getWarnings().stream().anyMatch(w -> w.contains("only one of")));
    }

    @Test
    void rowOrderGrowthIsGoneWithoutAPeriodColumn() {
        var out = new ReportComposer(new AnalyticsService()).compose(
                kpi(ReportSpecification.Section.builder().revenueColumn("Amount").costColumn("Cost")), rows(100, 40, 300, 80));
        assertTrue(out.getSections().get(0).getMetrics().stream().noneMatch(m -> m.getName().startsWith("Growth")));
        assertNull(out.getPeriodStart());
    }
}
