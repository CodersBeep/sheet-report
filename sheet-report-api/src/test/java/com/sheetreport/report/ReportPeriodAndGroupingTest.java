package com.sheetreport.report;

import com.sheetreport.analytics.AnalyticsService;
import com.sheetreport.analytics.MetricResult;
import com.sheetreport.common.DataTable;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ReportPeriodAndGroupingTest {

    private final ReportComposer composer = new ReportComposer(new AnalyticsService());

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static DataTable table(List<Map<String, Object>> rows) {
        return DataTable.builder().rows(rows).build();
    }

    private static BigDecimal bd(String v) { return new BigDecimal(v); }

    private static void assertDecimal(String expected, BigDecimal actual) {
        assertNotNull(actual, "expected " + expected + " but was null");
        assertEquals(0, bd(expected).compareTo(actual), "expected " + expected + " but was " + actual);
    }

    private static ReportSpecification.Section.SectionBuilder section(String type) {
        return ReportSpecification.Section.builder().type(type).title(type);
    }

    private static ReportSpecification spec(String periodColumn, String granularity, String currency, ReportSpecification.Section... sections) {
        return ReportSpecification.builder().title("T").periodColumn(periodColumn).granularity(granularity).currency(currency)
                .sections(new ArrayList<>(Arrays.asList(sections))).build();
    }

    private static MetricResult metric(ReportSpecification.Section s, String name) {
        return s.getMetrics().stream().filter(m -> m.getName().equals(name)).findFirst().orElseThrow();
    }

    // ------------------------------------------------------------------ the architecture example

    private DataTable architecture() {
        long[] rev = {80000, 95000, 120000, 150000, 180000, 220000};
        long[] exp = {50000, 55000, 65000, 75000, 90000, 110000};
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < 6; i++) rows.add(row("Date", "2026-0" + (i + 1) + "-15", "Revenue", rev[i], "Expenses", exp[i]));
        return table(rows);
    }

    @Test
    void architectureExampleHasPeriodGrowthAndNoRowOrderGrowth() {
        var out = composer.compose(spec("Date", null, "USD",
                section("kpi").revenueColumn("Revenue").costColumn("Expenses").build()), architecture());
        var kpi = out.getSections().get(0);
        assertDecimal("845000", metric(kpi, "Total Revenue").getValue());
        assertDecimal("445000", metric(kpi, "Total Expenses").getValue());
        assertDecimal("400000", metric(kpi, "Revenue less expenses").getValue());
        assertDecimal("47.34", metric(kpi, "Margin").getValue());
        assertDecimal("175.00", metric(kpi, "Growth (first to last month)").getValue());
        assertEquals("%", metric(kpi, "Growth (first to last month)").getUnit());
        assertTrue(kpi.getMetrics().stream().noneMatch(m -> m.getName().equals("Growth")));
        assertEquals("2026-01-15", out.getPeriodStart());
        assertEquals("2026-06-15", out.getPeriodEnd());
    }

    @Test
    void summaryTextForArchitectureExampleIsExact() {
        var out = composer.compose(spec("Date", null, "USD",
                section("kpi").revenueColumn("Revenue").costColumn("Expenses").build(),
                section("summary").build()), architecture());
        assertEquals("This report covers Jan 15, 2026 to Jun 15, 2026. "
                + "Revenue was $845,000 and expenses were $445,000, leaving $400,000 (a 47.34% margin).",
                out.getSections().get(1).getText());
    }

    @Test
    void summaryWithoutCostOrPeriodAdaptsAndEmptyWhenNothingIsAvailable() {
        var noCost = composer.compose(spec(null, null, "USD",
                section("kpi").revenueColumn("Revenue").build(), section("summary").build()), architecture());
        assertEquals("Revenue was $845,000.", noCost.getSections().get(1).getText());
        var empty = composer.compose(spec(null, null, "USD", section("summary").build()), architecture());
        assertEquals("", empty.getSections().get(0).getText());
    }

    // ------------------------------------------------------------------ the invoice dataset

    /** 10 invoices a month in Jan, Feb, Apr and Jun 2026 (March and May have none), US dates, "$1,200.00" amounts. */
    private DataTable invoices() {
        String[] clients = {"Acme", "Beta", "Cora"};
        List<Map<String, Object>> rows = new ArrayList<>();
        int[] months = {1, 2, 4, 6};
        for (int m : months) {
            for (int i = 0; i < 10; i++) {
                rows.add(row("Invoice Date", m + "/" + (5 + i) + "/2026", "Client", clients[i % 3],
                        "Hours", 8, "Amount", "$1,200.00", "Cost", "$700.00"));
            }
        }
        return table(rows);
    }

    @Test
    void invoiceDatasetBucketsMonthsFillsGapsAndSetsPeriod() {
        var out = composer.compose(spec("Invoice Date", "MONTH", "USD",
                section("chart").chartType("bar").groupBy("Invoice Date").measures(List.of("Amount")).build(),
                section("kpi").revenueColumn("Amount").costColumn("Cost").build()), invoices());
        var chart = out.getSections().get(0);
        assertEquals(List.of("Jan 2026", "Feb 2026", "Mar 2026", "Apr 2026", "May 2026", "Jun 2026"), chart.getLabels());
        var values = chart.getSeries().get(0).getValues();
        assertEquals("Amount", chart.getSeries().get(0).getName());
        assertDecimal("12000", values.get(0));
        assertDecimal("12000", values.get(1));
        assertDecimal("0", values.get(2));
        assertDecimal("12000", values.get(3));
        assertDecimal("0", values.get(4));
        assertDecimal("12000", values.get(5));
        assertEquals("2026-01-05", out.getPeriodStart());
        assertEquals("2026-06-14", out.getPeriodEnd());
        var kpi = out.getSections().get(1);
        assertDecimal("48000", metric(kpi, "Total Revenue").getValue());
        assertDecimal("0.00", metric(kpi, "Growth (first to last month)").getValue()); // Jan 12,000 -> Jun 12,000
    }

    @Test
    void gapsAreNullForAverageAndZeroForCount() {
        var avg = composer.compose(spec("Invoice Date", null, "USD",
                section("chart").groupBy("Invoice Date").measures(List.of("Amount")).aggregation("AVG").build()), invoices());
        var v = avg.getSections().get(0).getSeries().get(0).getValues();
        assertDecimal("1200.00", v.get(0));
        assertNull(v.get(2));
        assertNull(v.get(4));
        var count = composer.compose(spec("Invoice Date", null, "USD",
                section("chart").groupBy("Invoice Date").aggregation("COUNT").build()), invoices());
        var s = count.getSections().get(0).getSeries();
        assertEquals("Count", s.get(0).getName());
        assertDecimal("10", s.get(0).getValues().get(0));
        assertDecimal("0", s.get(0).getValues().get(2));
    }

    @Test
    void quarterAndYearLabels() {
        var q = composer.compose(spec("Invoice Date", "QUARTER", "USD",
                section("table").groupBy("Invoice Date").measures(List.of("Amount")).build()), invoices());
        assertEquals(List.of("Q1 2026", "Q2 2026"), q.getSections().get(0).getLabels());
        assertDecimal("24000", q.getSections().get(0).getSeries().get(0).getValues().get(0));
        var y = composer.compose(spec("Invoice Date", "YEAR", "USD",
                section("table").groupBy("Invoice Date").measures(List.of("Amount")).build()), invoices());
        assertEquals(List.of("2026"), y.getSections().get(0).getLabels());
        assertDecimal("48000", y.getSections().get(0).getSeries().get(0).getValues().get(0));
    }

    @Test
    void chartWithoutGroupByKeepsRawRowBehaviour() {
        var out = composer.compose(spec("Invoice Date", null, "USD",
                section("chart").dataPoints(List.of("Invoice Date", "Amount")).build()), invoices());
        assertEquals(40, out.getSections().get(0).getLabels().size());
        assertEquals("1/5/2026", out.getSections().get(0).getLabels().get(0));
    }

    // ------------------------------------------------------------------ dates

    @Test
    void dayFirstIsInferredOnlyWhenAFirstComponentExceedsTwelve() {
        var dayFirst = composer.compose(spec("Date", null, "USD", section("kpi").revenueColumn("Amount").build()),
                table(List.of(row("Date", "25/12/2025", "Amount", 1), row("Date", "3/1/2026", "Amount", 1))));
        assertEquals("2025-12-25", dayFirst.getPeriodStart());
        assertEquals("2026-01-03", dayFirst.getPeriodEnd()); // 3 January, not 1 March
        assertTrue(dayFirst.getSections().get(0).getWarnings().stream().anyMatch(w -> w.contains("day/month/year")));

        var us = composer.compose(spec("Date", null, "USD", section("kpi").revenueColumn("Amount").build()),
                table(List.of(row("Date", "12/25/2025", "Amount", 1), row("Date", "3/1/2026", "Amount", 1))));
        assertEquals("2025-12-25", us.getPeriodStart());
        assertEquals("2026-03-01", us.getPeriodEnd());
        assertTrue(us.getSections().get(0).getWarnings() == null
                || us.getSections().get(0).getWarnings().stream().noneMatch(w -> w.contains("day/month/year")));
    }

    @Test
    void acceptsAllSupportedFormats() {
        var out = composer.compose(spec("Date", null, "USD", section("kpi").revenueColumn("Amount").build()), table(List.of(
                row("Date", "2026-03-01T10:15:00", "Amount", 1), row("Date", "2026/03/02", "Amount", 1),
                row("Date", "3/3/2026", "Amount", 1), row("Date", "3/4/26", "Amount", 1))));
        assertEquals("2026-03-01", out.getPeriodStart());
        assertEquals("2026-03-04", out.getPeriodEnd());
        assertTrue(out.getSections().get(0).getWarnings().stream().noneMatch(w -> w.contains("readable date") || w.contains("day/month/year")));
    }

    @Test
    void unparseableAndBlankDatesAreCountedInAWarningNotSilentlyUsed() {
        var out = composer.compose(spec("Date", null, "USD",
                section("kpi").revenueColumn("Amount").build(),
                section("chart").groupBy("Date").measures(List.of("Amount")).build()),
                table(List.of(row("Date", "not a date", "Amount", 5), row("Date", "", "Amount", 7),
                        row("Date", "2026-01-10", "Amount", 100), row("Date", "2026-02-10", "Amount", 50))));
        String expected = "2 row(s) have no readable date in \"Date\" and were left out of period figures.";
        assertTrue(out.getSections().get(0).getWarnings().contains(expected));
        assertTrue(out.getSections().get(1).getWarnings().contains(expected));
        assertDecimal("162", metric(out.getSections().get(0), "Total Revenue").getValue()); // totals still use every row
        assertDecimal("-50.00", metric(out.getSections().get(0), "Growth (first to last month)").getValue());
        assertDecimal("100", out.getSections().get(1).getSeries().get(0).getValues().get(0)); // unreadable rows not in buckets
    }

    @Test
    void growthIsOmittedWithAWarningForOneBucketOrAZeroFirstBucket() {
        var one = composer.compose(spec("Date", null, "USD", section("kpi").revenueColumn("Amount").build()),
                table(List.of(row("Date", "2026-01-10", "Amount", 5), row("Date", "2026-01-20", "Amount", 7))));
        assertTrue(one.getSections().get(0).getMetrics().stream().noneMatch(m -> m.getName().startsWith("Growth")));
        assertTrue(one.getSections().get(0).getWarnings().stream().anyMatch(w -> w.contains("only one month")));
        var zero = composer.compose(spec("Date", null, "USD", section("kpi").revenueColumn("Amount").build()),
                table(List.of(row("Date", "2026-01-10", "Amount", 0), row("Date", "2026-02-20", "Amount", 7))));
        assertTrue(zero.getSections().get(0).getMetrics().stream().noneMatch(m -> m.getName().startsWith("Growth")));
        assertTrue(zero.getSections().get(0).getWarnings().stream().anyMatch(w -> w.contains("first month is zero")));
    }

    // ------------------------------------------------------------------ compare

    private DataTable twoMonths() {
        return table(List.of(
                row("Date", "2026-07-03", "Revenue", 600, "Cost", 360), row("Date", "2026-07-20", "Revenue", 400, "Cost", 240),
                row("Date", "2026-08-02", "Revenue", 1000, "Cost", 500), row("Date", "2026-08-25", "Revenue", 500, "Cost", 250),
                row("Date", "2026-08-31", "Revenue", 0, "Cost", 0)));
    }

    @Test
    void compareGivesLatestPeriodWithPercentAndPointChanges() {
        var out = composer.compose(spec("Date", null, "USD",
                section("kpi").revenueColumn("Revenue").costColumn("Cost").compare(true).build(),
                section("summary").build()), twoMonths());
        var kpi = out.getSections().get(0);
        assertEquals("Aug 2026", kpi.getCurrentPeriodLabel());
        assertEquals("Jul 2026", kpi.getPreviousPeriodLabel());
        var rev = metric(kpi, "Total Revenue");
        assertDecimal("1500", rev.getValue());
        assertDecimal("1000", rev.getPreviousValue());
        assertDecimal("50.00", rev.getChange());
        assertEquals("%", rev.getChangeUnit());
        var margin = metric(kpi, "Margin");
        assertDecimal("50.00", margin.getValue());
        assertDecimal("40.00", margin.getPreviousValue());
        assertDecimal("10.00", margin.getChange());
        assertEquals("pts", margin.getChangeUnit());
        assertDecimal("25.00", metric(kpi, "Total Expenses").getChange()); // 750 vs 600
        assertTrue(kpi.getMetrics().stream().noneMatch(m -> m.getName().startsWith("Growth")));
        assertEquals("Revenue for Aug 2026 was $1,500, up 50% from $1,000 in Jul 2026.", out.getSections().get(1).getText().replaceFirst("^This report covers [^.]*\\. ", ""));
    }

    @Test
    void compareWithZeroPreviousHasNoChange() {
        var out = composer.compose(spec("Date", null, "USD", section("kpi").revenueColumn("Revenue").costColumn("Cost").compare(true).build()),
                table(List.of(row("Date", "2026-07-03", "Revenue", 0, "Cost", 0), row("Date", "2026-08-02", "Revenue", 500, "Cost", 250))));
        var kpi = out.getSections().get(0);
        var rev = metric(kpi, "Total Revenue");
        assertDecimal("0", rev.getPreviousValue());
        assertNull(rev.getChange());
        var margin = metric(kpi, "Margin");
        assertNull(margin.getPreviousValue()); // margin is undefined for a zero-revenue month
        assertNull(margin.getChange());
    }

    @Test
    void compareWithAMissingMonthTreatsItAsZeroNotAsTheMonthBefore() {
        var out = composer.compose(spec("Date", null, "USD", section("kpi").revenueColumn("Revenue").compare(true).build()),
                table(List.of(row("Date", "2026-06-03", "Revenue", 900), row("Date", "2026-08-02", "Revenue", 500),
                        row("Date", "2026-08-31", "Revenue", 0))));
        var kpi = out.getSections().get(0);
        assertEquals("Jul 2026", kpi.getPreviousPeriodLabel());
        assertDecimal("0", metric(kpi, "Total Revenue").getPreviousValue());
        assertNull(metric(kpi, "Total Revenue").getChange());
    }

    @Test
    void compareWithASingleBucketWarnsAndLeavesComparisonEmpty() {
        var out = composer.compose(spec("Date", null, "USD", section("kpi").revenueColumn("Revenue").compare(true).build()),
                table(List.of(row("Date", "2026-08-02", "Revenue", 500), row("Date", "2026-08-09", "Revenue", 100))));
        var kpi = out.getSections().get(0);
        assertDecimal("600", metric(kpi, "Total Revenue").getValue());
        assertNull(metric(kpi, "Total Revenue").getChange());
        assertNull(metric(kpi, "Total Revenue").getPreviousValue());
        assertNull(kpi.getPreviousPeriodLabel());
        assertEquals("Aug 2026", kpi.getCurrentPeriodLabel());
        assertTrue(kpi.getWarnings().contains("Only one month of data, so there is nothing to compare with."));
    }

    @Test
    void compareWithoutPeriodColumnIsIgnoredWithAWarning() {
        var out = composer.compose(spec(null, null, "USD", section("kpi").revenueColumn("Revenue").compare(true).build()), twoMonths());
        var kpi = out.getSections().get(0);
        assertDecimal("2500", metric(kpi, "Total Revenue").getValue()); // whole data set
        assertNull(metric(kpi, "Total Revenue").getChange());
        assertNull(kpi.getCurrentPeriodLabel());
        assertTrue(kpi.getWarnings().stream().anyMatch(w -> w.contains("Comparison needs a date column")));
    }

    @Test
    void compareWorksForPlainColumnAggregatesAndQuarters() {
        var out = composer.compose(spec("Date", "QUARTER", "USD",
                section("kpi").dataPoints(List.of("Revenue")).aggregation("AVG").compare(true).build()),
                table(List.of(row("Date", "2026-01-03", "Revenue", 100), row("Date", "2026-02-03", "Revenue", 200),
                        row("Date", "2026-06-30", "Revenue", 300))));
        var m = out.getSections().get(0).getMetrics().get(0);
        assertEquals("Q2 2026", out.getSections().get(0).getCurrentPeriodLabel());
        assertDecimal("300.00", m.getValue());
        assertDecimal("150.00", m.getPreviousValue());
        assertDecimal("100.00", m.getChange());
    }

    // ------------------------------------------------------------------ category grouping

    private DataTable regions() {
        return table(List.of(
                row("Region", "A", "Amount", 100), row("Region", "B", "Amount", 40),
                row("Region", "C", "Amount", 10), row("Region", "C", "Amount", 10), row("Region", "C", "Amount", 10), row("Region", "C", "Amount", 10),
                row("Region", "D", "Amount", 20)));
    }

    @Test
    void topNWithAnAverageLeavesTheRestOutInsteadOfAnOtherBar() {
        var out = composer.compose(spec(null, null, "USD",
                section("chart").groupBy("Region").measures(List.of("Amount")).aggregation("AVG").topN(2).build()), regions());
        var chart = out.getSections().get(0);
        // "Other" is the rest added up; for an average there is nothing meaningful to add, so the rest is left out.
        assertEquals(List.of("A", "B"), chart.getLabels());
        var v = chart.getSeries().get(0).getValues();
        assertDecimal("100.00", v.get(0));
        assertDecimal("40.00", v.get(1));
        assertTrue(chart.getWarnings().stream().anyMatch(w -> w.contains("are left out")), chart.getWarnings().toString());
    }

    @Test
    void groupsAreOrderedByFirstMeasureDescendingThenLabel() {
        var out = composer.compose(spec(null, null, "USD",
                section("table").groupBy("Region").measures(List.of("Amount")).build()), table(List.of(
                row("Region", "Z", "Amount", 50), row("Region", "B", "Amount", 50), row("Region", "A", "Amount", 10), row("Region", "Q", "Amount", 90))));
        assertEquals(List.of("Q", "B", "Z", "A"), out.getSections().get(0).getLabels());
    }

    @Test
    void sumTopNOtherAndTableTotalsAddUp() {
        var out = composer.compose(spec(null, null, "USD",
                section("table").groupBy("Region").measures(List.of("Amount")).topN(1).build()), regions());
        var t = out.getSections().get(0);
        assertEquals(List.of("A", "Other"), t.getLabels());
        assertDecimal("100", t.getSeries().get(0).getValues().get(0));
        assertDecimal("100", t.getSeries().get(0).getValues().get(1)); // B 40 + C 40 + D 20
        assertEquals(1, t.getTotals().size());
        assertDecimal("200", t.getTotals().get(0));
    }

    @Test
    void countAggregationCountsRowsAndIgnoresMeasureValues() {
        var out = composer.compose(spec(null, null, "USD",
                section("table").groupBy("Region").measures(List.of("Amount")).aggregation("COUNT").build()), regions());
        var t = out.getSections().get(0);
        assertEquals(List.of("C", "A", "B", "D"), t.getLabels());
        assertEquals("Count", t.getSeries().get(0).getName());
        assertDecimal("4", t.getSeries().get(0).getValues().get(0));
        assertDecimal("7", t.getTotals().get(0));
        assertNull(t.getWarnings());
    }

    @Test
    void averageMinMaxTotalsAreNull() {
        for (String agg : List.of("AVG", "MIN", "MAX")) {
            var out = composer.compose(spec(null, null, "USD",
                    section("table").groupBy("Region").measures(List.of("Amount")).aggregation(agg).build()), regions());
            assertEquals(1, out.getSections().get(0).getTotals().size());
            assertNull(out.getSections().get(0).getTotals().get(0), agg);
        }
    }

    @Test
    void blankGroupLabelBecomesBlankPlaceholderAndLabelsAreTrimmed() {
        var out = composer.compose(spec(null, null, "USD",
                section("table").groupBy("Region").measures(List.of("Amount")).build()), table(List.of(
                row("Region", "  North ", "Amount", 10), row("Region", "North", "Amount", 5),
                row("Region", "", "Amount", 3), row("Region", null, "Amount", 4))));
        var t = out.getSections().get(0);
        assertEquals(List.of("North", "(blank)"), t.getLabels());
        assertDecimal("15", t.getSeries().get(0).getValues().get(0));
        assertDecimal("7", t.getSeries().get(0).getValues().get(1));
    }

    @Test
    void multipleMeasuresAndSkippedCellsAreReported() {
        var out = composer.compose(spec(null, null, "USD",
                section("table").groupBy("Region").measures(List.of("Amount", "Hours")).build()), table(List.of(
                row("Region", "A", "Amount", "$1,200.00", "Hours", 8), row("Region", "A", "Amount", "n/a", "Hours", 2))));
        var t = out.getSections().get(0);
        assertEquals(2, t.getSeries().size());
        assertDecimal("1200", t.getSeries().get(0).getValues().get(0));
        assertDecimal("10", t.getSeries().get(1).getValues().get(0));
        assertTrue(t.getWarnings().stream().anyMatch(w -> w.contains("1 non-numeric cell(s) in \"Amount\"")));
    }

    @Test
    void summaryNamesTheLargestCategory() {
        var out = composer.compose(spec(null, null, "USD",
                section("table").groupBy("Region").measures(List.of("Amount")).build(), section("summary").build()), regions());
        assertEquals("A was the largest region, at $100 (50% of the total).", out.getSections().get(1).getText());
    }

    // ------------------------------------------------------------------ notes

    @Test
    void notesAreTrimmedAndOtherwiseUntouched() {
        String body = "Line one & <b>two</b>\n\nLine three 99.5%";
        var out = composer.compose(spec(null, null, "USD", section("notes").text("  \n" + body + "  \n").build()), architecture());
        assertEquals(body, out.getSections().get(0).getText());
    }

    @Test
    void notesOfExactlyTheLimitPassAndOneOverIsRejected() {
        var ok = composer.compose(spec(null, null, "USD", section("notes").text("x".repeat(5000)).build()), architecture());
        assertEquals(5000, ok.getSections().get(0).getText().length());

        var ex = assertThrows(ResponseStatusException.class, () ->
                composer.compose(spec(null, null, "USD", section("notes").text("x".repeat(5001)).build()), architecture()));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        assertEquals("Notes are limited to 5,000 characters.", ex.getReason());
    }

    // ------------------------------------------------------------------ default top N and like-for-like comparison

    private DataTable skus(int n) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 1; i <= n; i++) rows.add(row("SKU", "S" + String.format("%03d", i), "Amount", i));
        return table(rows);
    }

    private ReportSpecification.Section grouped(String type, Integer topN, DataTable t) {
        var out = composer.compose(spec(null, null, "USD",
                section(type).groupBy("SKU").measures(List.of("Amount")).aggregation("SUM").topN(topN).build()), t);
        return out.getSections().get(0);
    }

    @Test
    void chartOnManyCategoriesIsCappedAtTwelveWithOtherAndWarning() {
        var s = grouped("chart", null, skus(314));
        assertEquals(13, s.getLabels().size());
        assertEquals("S314", s.getLabels().get(0));
        assertEquals("Other", s.getLabels().get(12));
        // 314..303 kept; others are 1..302 = 302*303/2
        assertDecimal("45753", s.getSeries().get(0).getValues().get(12));
        assertTrue(s.getWarnings().contains("Showing the 12 largest of 314 SKU values; the other 302 are combined in \"Other\"."));
        assertEquals(13, grouped("chart", 0, skus(314)).getLabels().size());
    }

    @Test
    void explicitTopNIsUnchangedAndTablesAreNotCapped() {
        var c = grouped("chart", 5, skus(314));
        assertEquals(6, c.getLabels().size());
        assertTrue(c.getWarnings() == null);
        var t = grouped("table", null, skus(314));
        assertEquals(314, t.getLabels().size());
        assertTrue(t.getWarnings() == null);
        var few = grouped("chart", null, skus(12));
        assertEquals(12, few.getLabels().size());
        assertTrue(few.getWarnings() == null);
    }

    private ReportSpecification.Section compare(String granularity, DataTable t) {
        var out = composer.compose(spec("Date", granularity, "USD",
                section("kpi").revenueColumn("Revenue").compare(true).build(),
                section("summary").build()), t);
        return out.getSections().get(0);
    }

    @Test
    void incompleteQuarterComparesSameDaysIntoThePreviousQuarter() {
        var t = table(List.of(
                row("Date", "2026-04-10", "Revenue", 100), row("Date", "2026-05-15", "Revenue", 200),
                row("Date", "2026-05-25", "Revenue", 400), row("Date", "2026-06-10", "Revenue", 800),
                row("Date", "2026-07-05", "Revenue", 300), row("Date", "2026-08-19", "Revenue", 500)));
        var s = compare("QUARTER", t);
        assertEquals("Jul 1 \u2013 Aug 19, 2026", s.getCurrentPeriodLabel());
        assertEquals("Apr 1 \u2013 May 19, 2026", s.getPreviousPeriodLabel());
        var rev = metric(s, "Total Revenue");
        assertDecimal("800", rev.getValue());
        assertDecimal("300", rev.getPreviousValue());
        assertDecimal("166.67", rev.getChange());
        var summary = composer.compose(spec("Date", "QUARTER", "USD", section("kpi").revenueColumn("Revenue").compare(true).build(),
                section("summary").build()), t).getSections().get(1).getText();
        assertTrue(summary.contains("Revenue for Jul 1 \u2013 Aug 19, 2026 was $800, up 166.67% from $300 for Apr 1 \u2013 May 19, 2026."), summary);
    }

    @Test
    void incompleteMonthComparesSameDaysAndMarginUsesMatchedRows() {
        var t = table(List.of(
                row("Date", "2026-07-10", "Revenue", 100, "Cost", 50), row("Date", "2026-07-25", "Revenue", 900, "Cost", 900),
                row("Date", "2026-08-05", "Revenue", 50, "Cost", 10), row("Date", "2026-08-19", "Revenue", 150, "Cost", 90)));
        var out = composer.compose(spec("Date", "MONTH", "USD",
                section("kpi").revenueColumn("Revenue").costColumn("Cost").compare(true).build()), t);
        var s = out.getSections().get(0);
        assertEquals("Aug 1\u201319, 2026", s.getCurrentPeriodLabel());
        assertEquals("Jul 1\u201319, 2026", s.getPreviousPeriodLabel());
        var rev = metric(s, "Total Revenue");
        assertDecimal("200", rev.getValue());
        assertDecimal("100", rev.getPreviousValue());
        assertDecimal("100.00", rev.getChange());
        // margin now 50%, previous 50% (100 vs 50 cost)
        assertDecimal("50.00", metric(s, "Margin").getValue());
        assertDecimal("50.00", metric(s, "Margin").getPreviousValue());
        assertDecimal("0.00", metric(s, "Margin").getChange());
    }

    @Test
    void shortPreviousMonthClampsToItsEnd() {
        var t = table(List.of(
                row("Date", "2026-02-10", "Revenue", 100), row("Date", "2026-02-28", "Revenue", 100),
                row("Date", "2026-03-30", "Revenue", 50)));
        var s = compare("MONTH", t);
        assertEquals("Feb 1\u201328, 2026", s.getPreviousPeriodLabel());
        assertDecimal("200", metric(s, "Total Revenue").getPreviousValue());
    }

    @Test
    void completeLatestBucketKeepsOldLabelsAndBehaviour() {
        var t = table(List.of(
                row("Date", "2026-04-10", "Revenue", 100), row("Date", "2026-06-10", "Revenue", 800),
                row("Date", "2026-07-05", "Revenue", 300), row("Date", "2026-09-30", "Revenue", 500)));
        var s = compare("QUARTER", t);
        assertEquals("Q3 2026", s.getCurrentPeriodLabel());
        assertEquals("Q2 2026", s.getPreviousPeriodLabel());
        assertDecimal("800", metric(s, "Total Revenue").getValue());
        assertDecimal("900", metric(s, "Total Revenue").getPreviousValue());
    }

    @Test
    void columnNamesInSentencesKeepAcronyms() {
        assertEquals("region", ReportComposer.inSentence("Region"));
        assertEquals("SKU", ReportComposer.inSentence("SKU"));
        assertEquals("customer name", ReportComposer.inSentence("Customer Name"));
    }

    @Test
    void monthlyDataDatedOnTheFirstIsAWholeMonthNotAnUnfinishedOne() {
        var rows = List.of(
                row("Month", "2026-10-01", "Line", "A", "Revenue", 100, "Cost", 40),
                row("Month", "2026-10-01", "Line", "B", "Revenue", 300, "Cost", 100),
                row("Month", "2026-11-01", "Line", "A", "Revenue", 150, "Cost", 50),
                row("Month", "2026-11-01", "Line", "B", "Revenue", 350, "Cost", 120));
        var out = composer.compose(spec("Month", "MONTH", "USD",
                section("kpi").revenueColumn("Revenue").costColumn("Cost").compare(true).build(),
                section("chart").groupBy("Line").measures(List.of("Revenue")).build(),
                section("summary").build()), table(rows));
        var kpi = out.getSections().get(0);
        assertEquals("Nov 2026", kpi.getCurrentPeriodLabel());
        assertEquals("Oct 2026", kpi.getPreviousPeriodLabel());
        assertEquals("2026-11-30", out.getPeriodEnd());
        String text = out.getSections().get(2).getText();
        assertTrue(text.contains("Nov 30, 2026"), text);
        assertFalse(text.contains("1–1"), text);
        // The breakdown is over both months, and says so after the single-month figure.
        assertTrue(text.contains("B was the largest line over Oct–Nov 2026, at $650"), text);
    }
}
