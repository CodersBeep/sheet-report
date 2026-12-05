package com.sheetreport.report;

import com.sheetreport.analytics.AnalyticsService;
import com.sheetreport.common.DataTable;
import com.sheetreport.profiling.ProfilingService;
import com.sheetreport.report.SuggestionModels.ColumnInfo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A file of scores rather than money (shaped like a country index: Country, Year, Rank, Total and sub-scores).
 * The suggested report must not add up the year, put "$" on scores, or show a share of a total of scores.
 */
class ScoreFileTest {

    private static final List<Map<String, Object>> ROWS = List.of(
            Map.of("Country", "Aland", "Year", 2023, "Rank", "1st", "Total", 111.9, "E1: Economy", 9.5),
            Map.of("Country", "Borduria", "Year", 2023, "Rank", "2nd", "Total", 108.9, "E1: Economy", 9.9),
            Map.of("Country", "Carpania", "Year", 2023, "Rank", "3rd", "Total", 60.2, "E1: Economy", 4.1),
            Map.of("Country", "Drevlin", "Year", 2023, "Rank", "4th", "Total", 14.5, "E1: Economy", 1.4));
    private static final List<String> HEADERS = List.of("Country", "Year", "Rank", "Total", "E1: Economy");

    @Test void yearIsALabelAndCountryIsALocation() {
        var profiles = new ProfilingService().profile(DataTable.builder().headers(HEADERS).rows(ROWS).build());
        var byName = new java.util.HashMap<String, com.sheetreport.profiling.model.ColumnProfile>();
        profiles.forEach(p -> byName.put(p.getColumnName(), p));
        assertFalse(byName.get("Year").isMeasure(), "a year is never an amount to add up");
        assertTrue(byName.get("Total").isMeasure());
        assertEquals("location", byName.get("Country").getSuggestedBusinessMeaning());
    }

    @Test void theSuggestionAveragesTheTotalScoreAndSkipsTheYear() {
        var cols = List.of(
                new ColumnInfo("Country", "TEXT", "CATEGORY", "Region / Country / Location"),
                new ColumnInfo("Year", "NUMBER", "VALUE", "Unmapped / Generic"), // even if the user leaves it as a value
                new ColumnInfo("Rank", "TEXT", "CATEGORY", "Unmapped / Generic"),
                new ColumnInfo("E1: Economy", "NUMBER", "VALUE", "Unmapped / Generic"),
                new ColumnInfo("Total", "NUMBER", "VALUE", "Unmapped / Generic"));
        var report = new ReportSuggester().suggest(ReportSuggester.OVERVIEW, cols);
        var kpi = report.sections().get(0);
        assertEquals(List.of("Total"), kpi.dataPoints());
        assertEquals("AVG", kpi.aggregation());
        var chart = report.sections().stream().filter(s -> "chart".equals(s.type())).findFirst().orElseThrow();
        assertEquals("Country", chart.groupBy());
        assertEquals(List.of("Total"), chart.measures());
        assertEquals("AVG", chart.aggregation());
    }

    @Test void scoresGetNoCurrencyNoOtherBarAndNoShareOfTotal() {
        var spec = ReportSpecification.builder().title("Index").currency("USD").sections(List.of(
                ReportSpecification.Section.builder().type("kpi").title("Key numbers").dataPoints(List.of("Total")).aggregation("AVG").build(),
                ReportSpecification.Section.builder().type("chart").title("Total by country").chartType("bar").groupBy("Country")
                        .measures(List.of("Total")).aggregation("AVG").topN(2).build(),
                ReportSpecification.Section.builder().type("summary").title("Summary").build())).build();
        var out = new ReportComposer(new AnalyticsService()).compose(spec, DataTable.builder().headers(HEADERS).rows(ROWS).build());
        var metric = out.getSections().get(0).getMetrics().get(0);
        assertEquals("", metric.getUnit(), "a score is not money");
        assertEquals(0, metric.getValue().compareTo(new java.math.BigDecimal("73.88")));
        assertEquals(List.of("Aland", "Borduria"), out.getSections().get(1).getLabels());
        String summary = out.getSections().get(2).getText();
        assertTrue(summary.contains("Aland had the highest Total, at 111.9."), summary);
        assertFalse(summary.contains("$"), summary);
        assertFalse(summary.contains("of the total"), summary);
    }

    @Test void aBareTotalIsNotMoneyButANamedTotalIs() {
        assertFalse(MoneyColumns.isMoney("Total", List.of()));
        assertFalse(MoneyColumns.isMoney("Value", List.of()));
        assertTrue(MoneyColumns.isMoney("Order total", List.of()));
        assertTrue(MoneyColumns.isMoney("Subtotal", List.of()));
        assertTrue(MoneyColumns.isMoney("Total", List.of("Total")), "a KPI revenue column is always money");
        assertTrue(MoneyColumns.isAdditive("Units sold", List.of()));
        assertFalse(MoneyColumns.isAdditive("Score", List.of()));
    }
}
