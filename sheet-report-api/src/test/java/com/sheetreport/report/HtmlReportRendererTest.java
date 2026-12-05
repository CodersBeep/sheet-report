package com.sheetreport.report;

import com.sheetreport.analytics.MetricResult;
import com.sheetreport.branding.BrandingConfig;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HtmlReportRendererTest {

    private final ReportService svc = new ReportService();

    private static BigDecimal d(String v) { return v == null ? null : new BigDecimal(v); }

    private static List<BigDecimal> vals(String... v) { return Arrays.stream(v).map(HtmlReportRendererTest::d).toList(); }

    private static ReportSpecification.Series series(String name, String... v) {
        return ReportSpecification.Series.builder().name(name).values(vals(v)).build();
    }

    private static ReportSpecification spec(ReportSpecification.Section... sections) {
        return ReportSpecification.builder().title("Report").sections(List.of(sections)).build();
    }

    private static ReportSpecification.Section.SectionBuilder section(String type, String title) {
        return ReportSpecification.Section.builder().type(type).title(title);
    }

    // ---- period line -------------------------------------------------------------------------------------

    @Test void periodLineUsesUsDatesAndAnEnDash() {
        ReportSpecification s = spec();
        s.setPeriodStart("2026-01-04");
        s.setPeriodEnd("2026-08-20");
        assertTrue(svc.toHtml(s).contains("<p class=\"period\">Jan 4, 2026 – Aug 20, 2026</p>"));
        s.setPeriodEnd("2026-01-04");
        assertTrue(svc.toHtml(s).contains("<p class=\"period\">Jan 4, 2026</p>"));
        assertFalse(svc.toHtml(spec()).contains("class=\"period\""));
    }

    // ---- KPI comparison ----------------------------------------------------------------------------------

    @Test void kpiComparisonLinesAreNeutralAndFormatted() {
        var up = MetricResult.builder().name("Revenue").value(d("1000")).unit("USD").previousValue(d("890")).change(d("12.3")).changeUnit("%").build();
        var down = MetricResult.builder().name("Costs").value(d("500")).unit("USD").previousValue(d("521")).change(d("-4.1")).changeUnit("%").build();
        var flat = MetricResult.builder().name("Orders").value(d("10")).unit("").previousValue(d("10")).change(d("0")).changeUnit("%").build();
        var pts = MetricResult.builder().name("Margin").value(d("51.2")).unit("%").previousValue(d("50")).change(d("1.2")).changeUnit("pts").build();
        var prevOnly = MetricResult.builder().name("Profit").value(d("500")).unit("USD").previousValue(d("45000")).build();
        var plain = MetricResult.builder().name("Plain").value(d("5")).unit("").build();
        var sec = section("kpi", "Headline").metrics(List.of(up, down, flat, pts, prevOnly, plain))
                .currentPeriodLabel("Aug 2026").previousPeriodLabel("Jul 2026").build();
        String html = svc.toHtml(spec(sec));
        assertTrue(html.contains("▲ 12.3% vs Jul 2026"));
        assertTrue(html.contains("▼ 4.1% vs Jul 2026"));
        assertTrue(html.contains("No change vs Jul 2026"));
        assertTrue(html.contains("▲ 1.2 pts vs Jul 2026"));
        assertTrue(html.contains("Previous: $45,000"));
        assertTrue(html.contains("Aug 2026 compared with Jul 2026"));
        assertEquals(5, html.split("class=\"cmp\"", -1).length - 1, "no comparison line for a metric without comparison data");
        assertFalse(html.contains("color:#0a0") || html.contains("green") || html.contains("red;"), "comparison is not red/green");
    }

    // ---- charts ------------------------------------------------------------------------------------------

    @Test void niceTicksAreRound() {
        assertEquals(List.of(0.0, 50000.0, 100000.0, 150000.0, 200000.0), HtmlReportRenderer.niceTicks(173725));
        assertEquals(List.of(0.0, 50.0, 100.0), HtmlReportRenderer.niceTicks(100));
        assertEquals(List.of(0.0, 0.5, 1.0), HtmlReportRenderer.niceTicks(0.9).subList(0, 3));
        assertEquals(List.of(-50.0, 0.0, 50.0, 100.0), HtmlReportRenderer.niceTicks(-40, 80));
    }

    @Test void categoryChartIsHorizontalBarsWithTruncatedLabels() {
        String longLabel = "Northwest Regional Distribution Partners Incorporated";
        var sec = section("chart", "By customer").groupBy("Customer").chartType("bar")
                .labels(List.of(longLabel, "Acme"))
                .series(List.of(series("Amount", "90000", "30000"))).build();
        ReportSpecification sp = spec(sec);
        sp.setCurrency("USD");
        String html = svc.toHtml(sp);
        assertTrue(html.contains("Northwest Regional Distrib…") || html.contains(HtmlReportRenderer.truncate(longLabel)));
        assertEquals(28, HtmlReportRenderer.truncate(longLabel).length());
        assertFalse(html.contains(longLabel), "full label is not drawn");
        assertTrue(html.contains("text-anchor=\"end\""), "labels sit on the left of the bars");
        assertTrue(html.contains(">$90,000<") && html.contains(">$30,000<"), "value label at the bar end, with the currency");
        assertTrue(html.contains("<rect "));
        assertFalse(html.contains("<polyline"));
        assertTrue(html.contains("class=\"legend\""));
    }

    @Test void periodChartIsALineWithTicksMarkersAndBreaksAtNulls() {
        var sec = section("chart", "Over time").groupBy("Date").chartType("line")
                .labels(List.of("Jan 2026", "Feb 2026", "Mar 2026", "Apr 2026", "May 2026"))
                .series(List.of(series("Revenue", "100000", "173725", null, "120000", "130000"))).build();
        ReportSpecification sp = spec(sec);
        sp.setPeriodColumn("Date");
        sp.setCurrency("USD");
        String html = svc.toHtml(sp);
        for (String tick : List.of(">$0<", ">$50,000<", ">$100,000<", ">$150,000<", ">$200,000<")) assertTrue(html.contains(tick), tick);
        assertEquals(4, html.split("<circle", -1).length - 1, "a marker per real point, none for the null");
        assertEquals(2, html.split("<polyline", -1).length - 1, "the null splits the line into two runs");
        assertTrue(html.contains(">Jan 2026<"));
    }

    @Test void hoursAxisAndLabelsHaveNoCurrencyButRevenueCostAndAmountDo() {
        var hours = section("chart", "Hours by month").groupBy("Date").chartType("line").labels(List.of("Jan 2026", "Feb 2026"))
                .series(List.of(series("Hours", "500", "1500"))).build();
        ReportSpecification sp = spec(hours);
        sp.setPeriodColumn("Date");
        sp.setCurrency("USD");
        String html = svc.toHtml(sp);
        assertTrue(html.contains(">1,500<") && !html.contains("$"), "no currency on an hours axis");
        var bars = section("chart", "Hours by person").groupBy("Person").labels(List.of("A")).series(List.of(series("Hours", "1500"))).build();
        sp.setSections(List.of(bars));
        html = svc.toHtml(sp);
        assertTrue(html.contains(">1,500<") && !html.contains("$"));
        var money = section("chart", "Rev").groupBy("Date").chartType("line").labels(List.of("Jan 2026", "Feb 2026"))
                .series(List.of(series("Amount (USD)", "500", "1500"))).build();
        sp.setSections(List.of(money));
        assertTrue(svc.toHtml(sp).contains(">$1,500<"));
    }

    @Test void revenueCostAndAmountTablesShowTheCurrencyAndInrUsesTheRupee() {
        var t = section("table", "By branch").groupBy("Branch").labels(List.of("North"))
                .series(List.of(series("Revenue", "2865278"), series("Cost", "84882.5"), series("Hours", "1200")))
                .totals(vals("2865278", "84882.5", "1200")).build();
        ReportSpecification sp = spec(t);
        sp.setCurrency("INR");
        String html = svc.toHtml(sp);
        assertTrue(html.contains(">\u20b92,865,278<") && html.contains(">\u20b984,882.50<") && html.contains(">1,200<"), html);
        var usd = section("table", "T").groupBy("B").labels(List.of("N")).series(List.of(series("Amount (USD)", "84882.5"))).build();
        sp.setCurrency("USD");
        sp.setSections(List.of(usd));
        assertTrue(svc.toHtml(sp).contains(">$84,882.50<"));
    }

    @Test void kpiRevenueAndCostColumnsAreMoneyWhateverTheirNames() {
        var kpi = section("kpi", "K").revenueColumn("Takings").costColumn("Outgoings").build();
        var t = section("table", "T").groupBy("B").labels(List.of("N")).series(List.of(series("Takings", "10"), series("Widgets", "10"))).build();
        ReportSpecification sp = spec(kpi, t);
        sp.setCurrency("USD");
        String html = svc.toHtml(sp);
        assertTrue(html.contains(">$10<") && html.contains(">10<"));
    }

    @Test void moneyRuleSeparatesAmountsFromCounts() {
        for (String n : List.of("Revenue", "Cost", "Amount (USD)", "Unit Price", "Sales", "Fee INR", "$ Spend")) assertTrue(MoneyColumns.isMoney(n, List.of()), n);
        for (String n : List.of("Hours", "Units Sold", "Qty", "Quantity", "Order Count", "Days", "Number of Orders", "Total Hours", "Branch")) assertFalse(MoneyColumns.isMoney(n, List.of()), n);
        assertTrue(MoneyColumns.isMoney("Takings", List.of("takings")));
    }

    @Test void lineChartThinsXLabelsToTwelve() {
        List<String> labels = new ArrayList<>();
        List<String> values = new ArrayList<>();
        for (int i = 0; i < 40; i++) { labels.add("P" + i); values.add(String.valueOf(i + 1)); }
        var sec = section("chart", "Long").groupBy("Date").chartType("line").labels(labels)
                .series(List.of(ReportSpecification.Series.builder().name("V").values(vals(values.toArray(new String[0]))).build())).build();
        ReportSpecification sp = spec(sec);
        sp.setPeriodColumn("Date");
        String html = svc.toHtml(sp);
        long shown = labels.stream().filter(l -> html.contains(">" + l + "<")).count();
        assertTrue(shown <= 12 && shown >= 6, "shown " + shown);
    }

    @Test void currencyAppliesOnlyToMoneySeries() {
        var one = section("chart", "One").groupBy("Customer").labels(List.of("A")).series(List.of(series("Amount", "1500"))).build();
        var two = section("chart", "Two").groupBy("Customer").labels(List.of("A"))
                .series(List.of(series("Amount", "1500"), series("Hours", "20"))).build();
        ReportSpecification sp = spec(one);
        sp.setCurrency("USD");
        assertTrue(svc.toHtml(sp).contains(">$1,500<"));
        sp.setSections(List.of(two));
        String html = svc.toHtml(sp);
        assertTrue(html.contains(">$1,500<") && html.contains(">20<") && !html.contains("$20"), "Amount is money, Hours is not");
        sp.setCurrency(null);
        sp.setSections(List.of(one));
        assertTrue(svc.toHtml(sp).contains(">1,500<"));
    }

    @Test void extraSeriesAreDroppedWithAVisibleNote() {
        var sec = section("chart", "Many").groupBy("Customer").labels(List.of("A", "B"))
                .series(List.of(series("S1", "1", "2"), series("S2", "1", "2"), series("S3", "1", "2"), series("S4", "9", "9"))).build();
        String html = svc.toHtml(spec(sec));
        assertTrue(html.contains("Showing the first 3 of 4 series"));
        assertTrue(html.contains("S3") && !html.contains("S4"));
        assertTrue(html.contains("#257de0") && html.contains("#f47230") && html.contains("#00b894"));
    }

    @Test void legacyChartWithoutGroupByStillRenders() {
        var sec = section("chart", "Raw").chartType("bar").labels(List.of("r1", "r2"))
                .series(List.of(series("Revenue", "10", "20"))).build();
        String html = svc.toHtml(spec(sec));
        assertEquals(2, html.split("<rect ", -1).length - 1);
        assertTrue(html.contains(">r1<") && html.contains(">Revenue<"));
        var empty = section("chart", "Empty").chartType("line").labels(List.of()).series(List.of()).build();
        assertTrue(svc.toHtml(spec(empty)).contains("No data to chart."));
    }

    // ---- tables ------------------------------------------------------------------------------------------

    @Test void tableHasHeaderRightAlignedNumbersAndABoldTotalsRow() {
        var sec = section("table", "By region").groupBy("Region").labels(List.of("East", "West"))
                .series(List.of(series("Revenue", "1000", "2500.5"), series("Hours", "10", null)))
                .totals(vals("3500.5", null)).build();
        String html = svc.toHtml(spec(sec));
        assertTrue(html.contains("<th>Region</th><th>Revenue</th><th>Hours</th>"));
        assertTrue(html.contains("<td>East</td><td>1,000</td><td>10</td>"));
        assertTrue(html.contains("<td>West</td><td>2,500.5</td><td>&ndash;</td>"));
        assertTrue(html.contains("<tr class=\"total\"><td>Total</td><td>3,500.5</td><td>&ndash;</td></tr>"));
        assertTrue(html.contains("tr.total td{font-weight:700"));
        assertTrue(html.contains("text-align:right") && html.contains("tabular-nums") && html.contains("nth-child(even)") && html.contains("tr{break-inside:avoid}"));
        var noTotals = section("table", "T").groupBy("Region").labels(List.of("East")).series(List.of(series("Revenue", "1"))).build();
        assertFalse(svc.toHtml(spec(noTotals)).contains("class=\"total\""));
    }

    // ---- notes and summary -------------------------------------------------------------------------------

    @Test void notesAreEscapedKeepLineBreaksAndSitUnderTheirTitle() {
        var sec = section("notes", "Accountant's notes").text("Check <script>alert(1)</script>\nSecond line & more\r\nThird").build();
        String html = svc.toHtml(spec(sec));
        assertTrue(html.contains("<h2>Accountant&#39;s notes</h2>"));
        assertTrue(html.contains("<div class=\"notes\">Check &lt;script&gt;alert(1)&lt;/script&gt;<br>Second line &amp; more<br>Third</div>"));
        assertFalse(html.contains("<script>"));
        assertTrue(html.contains(".notes{border-left:4px solid"));
        assertFalse(svc.toHtml(spec(section("notes", "Empty notes").text("  ").build())).contains("Empty notes"));
    }

    @Test void summaryIsSplitIntoParagraphsOnBlankLines() {
        var sec = section("summary", "Summary").text("First sentence. Second sentence.\n\nSecond paragraph <b>.\n\n\nThird.").build();
        String html = svc.toHtml(spec(sec));
        assertTrue(html.contains("<p>First sentence. Second sentence.</p><p>Second paragraph &lt;b&gt;.</p><p>Third.</p>"));
    }

    @Test void warningsStayVisibleUnderTheSection() {
        var sec = section("summary", "S").text("x").warnings(List.of("3 rows <skipped>")).build();
        assertTrue(svc.toHtml(spec(sec)).contains("<p class=\"warn\">3 rows &lt;skipped&gt;</p>"));
    }

    // ---- escaping, branding, watermark ---------------------------------------------------------------------

    @Test void noUserStringReachesTheHtmlUnescaped() {
        String evil = "<img src=x onerror=alert(1)>";
        var kpi = section("kpi", evil).metrics(List.of(MetricResult.builder().name(evil).value(d("1")).unit("").previousValue(d("1")).build()))
                .currentPeriodLabel(evil).previousPeriodLabel(evil).warnings(List.of(evil)).build();
        var bars = section("chart", evil).groupBy(evil).labels(List.of(evil)).series(List.of(series(evil, "5"))).warnings(List.of(evil)).build();
        var line = section("chart", evil).groupBy("D").chartType("line").labels(List.of(evil, evil)).series(List.of(series(evil, "5", "6"))).build();
        var legacy = section("chart", evil).labels(List.of(evil)).series(List.of(series(evil, "5"))).build();
        var table = section("table", evil).groupBy(evil).labels(List.of(evil)).series(List.of(series(evil, "5"))).build();
        var summary = section("summary", evil).text(evil).build();
        var notes = section("notes", evil).text(evil).build();
        ReportSpecification sp = spec(kpi, bars, line, legacy, table, summary, notes);
        sp.setTitle(evil);
        sp.setPeriodColumn("D");
        sp.setPeriodStart(evil);
        sp.setPeriodEnd("2026-01-01");
        String html = svc.toHtml(sp, true);
        assertFalse(html.contains("<img src=x"), "raw tag found");
        assertFalse(html.contains("onerror=alert(1)>"), "raw attribute payload found");
        assertTrue(html.contains("&lt;img src=x onerror=alert(1)&gt;"));
    }

    @Test void brandingAndWatermarkBehaveAsBefore() {
        ReportSpecification sp = spec();
        sp.setBranding(BrandingConfig.builder().primaryColor("#7b2d8e").fontFamily("Georgia, serif").build());
        String html = svc.toHtml(sp, true);
        assertTrue(html.contains("border-bottom:3px solid #7b2d8e") && html.contains("font-family:Georgia, serif"));
        assertTrue(html.contains("Made with SheetReport"));
        assertFalse(svc.toHtml(sp).contains("Made with SheetReport"));
        assertTrue(svc.toHtml(spec()).contains("#2a56e8"));
    }

    @Test void currencySymbolsTypedByTheUserFormatAsPrefix() {
        assertEquals("$1,000", MetricFormat.format(d("1000"), "$"));
        assertEquals("-€5", MetricFormat.format(d("-5"), "€"));
    }

    // ---- a realistic page for a human to open -----------------------------------------------------------------

    @Test void writesSampleReport() throws Exception {
        List<String> months = List.of("Jan 2026", "Feb 2026", "Mar 2026", "Apr 2026", "May 2026", "Jun 2026", "Jul 2026", "Aug 2026");
        var kpi = section("kpi", "Headline numbers").currentPeriodLabel("Aug 2026").previousPeriodLabel("Jul 2026")
                .metrics(List.of(
                        MetricResult.builder().name("Revenue").value(d("173725")).unit("USD").previousValue(d("154700")).change(d("12.3")).changeUnit("%").build(),
                        MetricResult.builder().name("Expenses").value(d("61420")).unit("USD").previousValue(d("64050")).change(d("-4.1")).changeUnit("%").build(),
                        MetricResult.builder().name("Revenue less expenses").value(d("112305")).unit("USD").previousValue(d("90650")).change(d("23.89")).changeUnit("%").build(),
                        MetricResult.builder().name("Margin").value(d("64.65")).unit("%").previousValue(d("58.60")).change(d("6.05")).changeUnit("pts").build()))
                .build();
        var trend = section("chart", "Revenue and expenses by month").groupBy("Date").chartType("line").labels(months)
                .series(List.of(series("Revenue", "98000", "112500", "131200", "127800", "149300", "158400", "154700", "173725"),
                        series("Expenses", "41200", "43900", "52000", "49800", "58100", "60200", "64050", "61420")))
                .build();
        var byCustomer = section("chart", "Revenue by customer").groupBy("Customer").chartType("bar")
                .labels(List.of("Northwest Regional Distribution Partners", "Acme Corporation", "Globex Industries", "Initech", "Umbrella Holdings", "Other"))
                .series(List.of(series("Revenue", "58200", "41350", "30100", "19800", "14275", "10000")))
                .warnings(List.of("2 row(s) have no readable amount and were left out.")).build();
        var table = section("table", "Revenue by region").groupBy("Region").labels(List.of("West", "East", "South", "North"))
                .series(List.of(series("Revenue", "70400", "52100", "31225", "20000"), series("Orders", "412", "301", "188", "97")))
                .totals(vals("173725", "998")).build();
        var summary = section("summary", "Summary").text("This report covers Jan 4, 2026 to Aug 20, 2026.\n\n"
                + "Revenue was $173,725 and expenses were $61,420, leaving $112,305 (a 64.65% margin).\n\n"
                + "In Aug 2026, revenue was $173,725, up 12.3% from Jul 2026.").build();
        var notes = section("notes", "Notes from your accountant")
                .text("Q3 revenue includes a one-time $12,000 licensing payment.\nExpenses exclude the equipment purchase planned for September.").build();
        ReportSpecification sp = ReportSpecification.builder().title("Monthly performance report").currency("USD")
                .periodColumn("Date").periodStart("2026-01-04").periodEnd("2026-08-20")
                .branding(BrandingConfig.builder().primaryColor("#1b6ca8").build())
                .sections(List.of(summary, kpi, trend, byCustomer, table, notes)).build();
        String html = svc.toHtml(sp, true);
        Path out = Path.of("target", "sample-report.html");
        Files.createDirectories(out.getParent());
        Files.writeString(out, html);
        assertTrue(Files.size(out) > 2000);
    }
}
