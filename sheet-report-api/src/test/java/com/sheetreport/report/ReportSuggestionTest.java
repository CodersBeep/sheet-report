package com.sheetreport.report;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReportSuggestionTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private String token;

    @BeforeEach void register() throws Exception {
        String email = "s-" + UUID.randomUUID() + "@example.com";
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", "correct horse battery"))))
                .andExpect(status().isOk()).andReturn();
        token = json.readTree(r.getResponse().getContentAsString()).get("token").asText();
    }

    private static Map<String, String> col(String name, String type, String role, String meaning) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("columnName", name); m.put("dataType", type); m.put("role", role); m.put("businessMeaning", meaning);
        return m;
    }

    private static List<Map<String, String>> invoice() {
        return List.of(
                col("Invoice Date", "DATE", "CATEGORY", "Transaction Date"),
                col("Client", "TEXT", "CATEGORY", "Customer ID / Name"),
                col("Region", "TEXT", "CATEGORY", "Region / Country / Location"),
                col("Service", "TEXT", "CATEGORY", "Product ID / Name"),
                col("Hours", "NUMBER", "VALUE", "Quantity / Volume"),
                col("Amount", "CURRENCY", "VALUE", "Revenue / Sales"),
                col("Cost", "CURRENCY", "VALUE", "Cost / Expense"));
    }

    private static List<Map<String, String>> tiny() {
        return List.of(
                col("Month", "TEXT", "CATEGORY", "Unmapped / Generic"),
                col("Revenue (INR)", "CURRENCY", "VALUE", "Revenue / Sales"),
                col("Expenses (INR)", "CURRENCY", "VALUE", "Cost / Expense"));
    }

    private JsonNode suggest(String templateId, List<Map<String, String>> cols) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        if (templateId != null) body.put("templateId", templateId);
        body.put("columns", cols);
        MvcResult r = mvc.perform(post("/api/reports/suggest").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(r.getResponse().getContentAsString());
    }

    private static List<JsonNode> sections(JsonNode report, String type) {
        List<JsonNode> out = new ArrayList<>();
        for (JsonNode s : report.get("sections")) if (type.equals(s.get("type").asText())) out.add(s);
        return out;
    }

    private static List<String> strings(JsonNode arr) {
        List<String> out = new ArrayList<>();
        if (arr != null) arr.forEach(n -> out.add(n.asText()));
        return out;
    }

    /** Every grouped section uses either only money or only non-money measures; invoice IDs never appear. */
    private static void assertGlobalRules(JsonNode report) {
        assertEquals("default", report.get("theme").asText());
        assertFalse(report.get("sections").isEmpty());
        for (JsonNode s : report.get("sections")) {
            List<String> measures = strings(s.get("measures"));
            assertFalse(measures.contains("Hours") && measures.contains("Amount"));
            assertFalse(measures.contains("Hours") && measures.contains("Cost"));
            assertNotEquals("Invoice No", s.path("groupBy").asText());
            for (String computed : List.of("metrics", "labels", "series", "totals", "warnings", "currentPeriodLabel"))
                assertFalse(s.has(computed), "computed field " + computed);
        }
        assertTrue(report.get("sections").findValuesAsText("type").stream().anyMatch(t -> t.equals("kpi") || t.equals("summary")));
    }

    // ---- templates list and security --------------------------------------------------------------------

    @Test void listsTheThreeTemplates() throws Exception {
        MvcResult r = mvc.perform(get("/api/reports/templates").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn();
        JsonNode n = json.readTree(r.getResponse().getContentAsString());
        assertEquals(List.of("overview", "monthly-pnl", "sales-breakdown"), n.findValuesAsText("id"));
        assertEquals("Business overview", n.get(0).get("name").asText());
        assertEquals("Monthly P&L snapshot", n.get(1).get("name").asText());
        assertEquals("Sales breakdown", n.get(2).get("name").asText());
        n.forEach(t -> assertFalse(t.get("description").asText().isBlank()));
    }

    @Test void requiresAuthentication() throws Exception {
        mvc.perform(get("/api/reports/templates")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/reports/suggest").contentType(MediaType.APPLICATION_JSON)
                .content("{\"columns\":[]}")).andExpect(status().isUnauthorized());
    }

    @Test void rejectsBadRequests() throws Exception {
        for (String body : List.of("{\"columns\":[]}", "{}", "{\"templateId\":\"overview\"}")) {
            MvcResult r = mvc.perform(post("/api/reports/suggest").header("Authorization", "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest()).andReturn();
            assertTrue(json.readTree(r.getResponse().getContentAsString()).get("error").asText().contains("at least one column"));
        }
        String unknown = json.writeValueAsString(Map.of("templateId", "nope", "columns", invoice()));
        MvcResult r = mvc.perform(post("/api/reports/suggest").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(unknown)).andExpect(status().isBadRequest()).andReturn();
        assertTrue(json.readTree(r.getResponse().getContentAsString()).get("error").asText().contains("Unknown template"));
    }

    // ---- invoice-style data --------------------------------------------------------------------------

    @Test void overviewForInvoiceData() throws Exception {
        JsonNode r = suggest(null, invoice()); // default template
        assertGlobalRules(r);
        assertEquals("Business overview", r.get("title").asText());
        assertEquals("Invoice Date", r.get("periodColumn").asText());
        assertEquals("MONTH", r.get("granularity").asText());

        JsonNode kpi = sections(r, "kpi").get(0);
        assertEquals("Key numbers", kpi.get("title").asText());
        assertEquals("Amount", kpi.get("revenueColumn").asText());
        assertEquals("Cost", kpi.get("costColumn").asText());
        assertTrue(kpi.get("compare").asBoolean());

        List<JsonNode> charts = sections(r, "chart");
        assertEquals(2, charts.size());
        JsonNode line = charts.get(0);
        assertEquals("line", line.get("chartType").asText());
        assertEquals("Invoice Date", line.get("groupBy").asText());
        assertEquals(List.of("Amount", "Cost"), strings(line.get("measures")));
        assertEquals("Revenue and cost by month", line.get("title").asText());
        JsonNode bar = charts.get(1);
        assertEquals("bar", bar.get("chartType").asText());
        assertEquals("Client", bar.get("groupBy").asText()); // Customer beats Product and Region
        assertEquals(List.of("Amount"), strings(bar.get("measures")));
        assertEquals(8, bar.get("topN").asInt());
        assertEquals("Revenue by client", bar.get("title").asText());

        assertEquals("Summary", sections(r, "summary").get(0).get("title").asText());
        JsonNode notes = sections(r, "notes").get(0);
        assertEquals("Notes", notes.get("title").asText());
        assertEquals("", notes.get("text").asText());
    }

    @Test void overviewCategoryPriority() throws Exception {
        List<Map<String, String>> noClient = new ArrayList<>(invoice());
        noClient.remove(1);
        assertEquals("Service", sections(suggest("overview", noClient), "chart").get(1).get("groupBy").asText());
        noClient.remove(2); // Service
        JsonNode r = suggest("overview", noClient);
        assertEquals("Region", sections(r, "chart").get(1).get("groupBy").asText());
        assertEquals("Revenue by region", sections(r, "chart").get(1).get("title").asText());
    }

    @Test void invoiceAndStatusColumnsAreNeverBreakdowns() throws Exception {
        List<Map<String, String>> cols = List.of(
                col("Invoice Date", "DATE", "CATEGORY", "Transaction Date"),
                col("Invoice No", "TEXT", "CATEGORY", "Order / Invoice ID"),
                col("Status", "TEXT", "CATEGORY", "Status / Stage"),
                col("Amount", "CURRENCY", "VALUE", "Revenue / Sales"));
        for (String t : List.of("overview", "monthly-pnl", "sales-breakdown")) {
            JsonNode r = suggest(t, cols);
            assertGlobalRules(r);
            for (JsonNode s : r.get("sections")) {
                String g = s.path("groupBy").asText();
                assertNotEquals("Invoice No", g);
                assertNotEquals("Status", g);
            }
        }
        // A generic text category is still used as the last resort.
        List<Map<String, String>> generic = List.of(
                col("Stream", "TEXT", "CATEGORY", "Unmapped / Generic"), col("Amount", "CURRENCY", "VALUE", "Revenue / Sales"));
        assertEquals("Stream", sections(suggest("overview", generic), "chart").get(0).get("groupBy").asText());
    }

    @Test void monthlyPnlForInvoiceData() throws Exception {
        JsonNode r = suggest("monthly-pnl", invoice());
        assertGlobalRules(r);
        assertEquals("Monthly P&L", r.get("title").asText());
        assertTrue(sections(r, "kpi").get(0).get("compare").asBoolean());
        JsonNode table = sections(r, "table").get(0);
        assertEquals("Invoice Date", table.get("groupBy").asText());
        assertEquals(List.of("Amount", "Cost"), strings(table.get("measures")));
        assertEquals("SUM", table.get("aggregation").asText());
        assertTrue(sections(r, "chart").isEmpty());
        assertEquals(1, sections(r, "summary").size());
        assertEquals(1, sections(r, "notes").size());
    }

    @Test void salesBreakdownForInvoiceData() throws Exception {
        JsonNode r = suggest("sales-breakdown", invoice());
        assertGlobalRules(r);
        assertEquals("Sales breakdown", r.get("title").asText());
        JsonNode kpi = sections(r, "kpi").get(0);
        assertFalse(kpi.has("compare") && kpi.get("compare").asBoolean());
        JsonNode table = sections(r, "table").get(0);
        assertEquals("Client", table.get("groupBy").asText());
        assertEquals(List.of("Amount"), strings(table.get("measures")));
        assertEquals(10, table.get("topN").asInt());
        assertEquals("Revenue by client", table.get("title").asText());
        JsonNode chart = sections(r, "chart").get(0);
        assertEquals("Service", chart.get("groupBy").asText()); // second best
        assertEquals("bar", chart.get("chartType").asText());
        assertEquals(8, chart.get("topN").asInt());
        assertEquals("Revenue by service", chart.get("title").asText());
        assertEquals(1, sections(r, "summary").size());
    }

    @Test void hoursNeverMixWithMoneyEvenWhenHoursComesFirst() throws Exception {
        List<Map<String, String>> cols = new ArrayList<>(invoice());
        cols.add(0, col("Hours Worked", "NUMBER", "VALUE", "Quantity / Volume"));
        for (String t : List.of("overview", "monthly-pnl", "sales-breakdown")) {
            for (JsonNode s : suggest(t, cols).get("sections")) {
                assertFalse(strings(s.get("measures")).contains("Hours Worked"));
                assertNotEquals("Hours Worked", s.path("revenueColumn").asText());
            }
        }
    }

    // ---- tiny example ---------------------------------------------------------------------------------

    @Test void tinyExampleHasNoPeriodAndNoCompare() throws Exception {
        for (String t : List.of("overview", "monthly-pnl", "sales-breakdown")) {
            JsonNode r = suggest(t, tiny());
            assertGlobalRules(r);
            assertFalse(r.has("periodColumn"));
            assertFalse(r.has("granularity"));
            JsonNode kpi = sections(r, "kpi").get(0);
            assertEquals("Revenue (INR)", kpi.get("revenueColumn").asText());
            assertEquals("Expenses (INR)", kpi.get("costColumn").asText());
            assertFalse(kpi.has("compare") && kpi.get("compare").asBoolean());
            for (JsonNode s : r.get("sections")) assertNotEquals("line", s.path("chartType").asText());
        }
        JsonNode overview = suggest("overview", tiny());
        JsonNode bar = sections(overview, "chart").get(0);
        assertEquals("Month", bar.get("groupBy").asText());
        assertEquals("Revenue by month", bar.get("title").asText());
        assertEquals("Monthly P&L", suggest("monthly-pnl", tiny()).get("title").asText());
    }

    // ---- degrade cases --------------------------------------------------------------------------------

    @Test void noDateMeansNoPeriodParts() throws Exception {
        List<Map<String, String>> cols = invoice().subList(1, 7);
        for (String t : List.of("overview", "monthly-pnl")) {
            JsonNode r = suggest(t, cols);
            assertFalse(r.has("periodColumn"));
            assertTrue(sections(r, "table").isEmpty());
            assertFalse(sections(r, "kpi").get(0).has("compare"));
            assertEquals("bar", sections(r, "chart").get(0).get("chartType").asText());
            assertEquals(1, sections(r, "chart").size());
        }
    }

    @Test void firstDateColumnIsUsedWhenNoneIsMarkedTransactionDate() throws Exception {
        List<Map<String, String>> cols = List.of(
                col("Created", "DATE", "CATEGORY", "Unmapped / Generic"), col("Amount", "CURRENCY", "VALUE", "Revenue / Sales"));
        JsonNode r = suggest("overview", cols);
        assertEquals("Created", r.get("periodColumn").asText());
        assertTrue(sections(r, "kpi").get(0).get("compare").asBoolean());
        List<Map<String, String>> two = List.of(
                col("Created", "DATE", "CATEGORY", "Unmapped / Generic"), col("Paid", "DATE", "CATEGORY", "Transaction Date"),
                col("Amount", "CURRENCY", "VALUE", "Revenue / Sales"));
        assertEquals("Paid", suggest("overview", two).get("periodColumn").asText());
    }

    @Test void noRevenueColumnFallsBackToFirstMoneyMeasure() throws Exception {
        List<Map<String, String>> cols = List.of(
                col("Date", "DATE", "CATEGORY", "Transaction Date"),
                col("Units", "NUMBER", "VALUE", "Quantity / Volume"),
                col("Fees", "CURRENCY", "VALUE", "Unmapped / Generic"),
                col("Customer", "TEXT", "CATEGORY", "Customer ID / Name"));
        JsonNode r = suggest("overview", cols);
        assertGlobalRules(r);
        JsonNode kpi = sections(r, "kpi").get(0);
        assertFalse(kpi.has("revenueColumn"));
        assertEquals(List.of("Fees"), strings(kpi.get("dataPoints")));
        assertEquals("SUM", kpi.get("aggregation").asText());
        assertTrue(kpi.get("compare").asBoolean());
        assertEquals(List.of("Fees"), strings(sections(r, "chart").get(0).get("measures")));
        assertEquals("Fees by customer", sections(r, "chart").get(1).get("title").asText());
    }

    @Test void noMoneyUsesFirstValueColumnAndNeverMixesCost() throws Exception {
        List<Map<String, String>> cols = List.of(
                col("Date", "DATE", "CATEGORY", "Transaction Date"),
                col("Hours", "NUMBER", "VALUE", "Quantity / Volume"),
                col("Cost", "CURRENCY", "VALUE", "Cost / Expense"));
        JsonNode r = suggest("overview", cols);
        assertGlobalRules(r);
        // Cost is the only money column here, so it is the measure; Hours stays out.
        assertEquals(List.of("Cost"), strings(sections(r, "kpi").get(0).get("dataPoints")));

        List<Map<String, String>> noMoney = List.of(
                col("Date", "DATE", "CATEGORY", "Transaction Date"),
                col("Hours", "NUMBER", "VALUE", "Quantity / Volume"),
                col("Units", "NUMBER", "VALUE", "Quantity / Volume"));
        JsonNode r2 = suggest("monthly-pnl", noMoney);
        assertEquals(List.of("Hours"), strings(sections(r2, "kpi").get(0).get("dataPoints")));
        assertEquals(List.of("Hours"), strings(sections(r2, "table").get(0).get("measures")));
    }

    @Test void noCategorySkipsBreakdowns() throws Exception {
        List<Map<String, String>> cols = List.of(col("Date", "DATE", "CATEGORY", "Transaction Date"),
                col("Amount", "CURRENCY", "VALUE", "Revenue / Sales"));
        JsonNode overview = suggest("overview", cols);
        assertEquals(1, sections(overview, "chart").size());
        assertEquals("line", sections(overview, "chart").get(0).get("chartType").asText());
        JsonNode sales = suggest("sales-breakdown", cols);
        assertTrue(sections(sales, "table").isEmpty());
        assertTrue(sections(sales, "chart").isEmpty());
        assertEquals(List.of("kpi", "summary"), sales.get("sections").findValuesAsText("type"));
    }

    @Test void singleColumnStillGivesAUsableReport() throws Exception {
        for (String t : List.of("overview", "monthly-pnl", "sales-breakdown")) {
            JsonNode value = suggest(t, List.of(col("Amount", "CURRENCY", "VALUE", "Revenue / Sales")));
            assertGlobalRules(value);
            assertEquals("kpi", value.get("sections").get(0).get("type").asText());
            JsonNode text = suggest(t, List.of(col("Name", "TEXT", "CATEGORY", "Customer ID / Name")));
            assertGlobalRules(text);
            assertTrue(sections(text, "kpi").isEmpty());
            JsonNode date = suggest(t, List.of(col("When", "DATE", "CATEGORY", "Transaction Date")));
            assertGlobalRules(date);
            assertEquals("When", date.get("periodColumn").asText());
            assertTrue(sections(date, "kpi").isEmpty());
        }
    }
}
