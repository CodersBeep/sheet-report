package com.sheetreport.recurring;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sheetreport.mail.EmailSender;
import com.sheetreport.report.ReportSpecification;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ClientSplitTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired DeliveryService deliveries;
    @Autowired RecurringReportRepository recurring;
    @Autowired WorkspaceOwners owners;
    @Autowired com.sheetreport.auth.WorkspaceAccounts accounts;
    @MockitoBean EmailSender email;

    private record User(String token, String workspaceId, String email) { }

    private User register() throws Exception {
        String address = "r-" + UUID.randomUUID() + "@example.com";
        var r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", address, "name", "Pat Owner", "password", "correct horse battery"))))
                .andExpect(status().isOk()).andReturn();
        JsonNode n = json.readTree(r.getResponse().getContentAsString());
        return new User(n.get("token").asText(), n.get("workspaceId").asText(), address);
    }

    private MockHttpServletRequestBuilder as(User u, MockHttpServletRequestBuilder b) {
        return b.header("Authorization", "Bearer " + u.token()).contentType(MediaType.APPLICATION_JSON);
    }

    private JsonNode call(User u, MockHttpServletRequestBuilder b, Object body, int expected) throws Exception {
        if (body != null) b = b.content(json.writeValueAsString(body));
        var r = mvc.perform(as(u, b)).andExpect(status().is(expected)).andReturn();
        String s = r.getResponse().getContentAsString();
        return s.isEmpty() ? null : (s.startsWith("{") || s.startsWith("[") ? json.readTree(s) : json.getNodeFactory().textNode(s));
    }

    private static final Map<String, Object> SPEC = Map.of(
            "title", "Acme monthly", "theme", "default", "currency", "USD", "periodColumn", "Date", "granularity", "MONTH",
            "sections", List.of(
                    Map.of("type", "kpi", "title", "Key figures", "dataPoints", List.of(), "revenueColumn", "Amount", "compare", true),
                    Map.of("type", "chart", "title", "By customer", "dataPoints", List.of(), "groupBy", "Customer",
                            "measures", List.of("Amount"), "chartType", "bar"),
                    Map.of("type", "notes", "title", "Notes", "dataPoints", List.of(), "text", "Thanks for your business.")));

    private static List<Map<String, Object>> rows(String month) {
        return List.of(
                Map.of("Date", month + "-03", "Customer", "Acme", "Amount", "100"),
                Map.of("Date", month + "-17", "Customer", "Globex", "Amount", "250"));
    }

    private String generate(User u) throws Exception {
        return call(u, post("/api/reports/generate"), Map.of("spec", SPEC, "rows", rows("2026-10")), 200).asText();
    }

    private static List<Map<String, Object>> clientRows() {
        return List.of(
                Map.of("Date", "2026-11-03", "Customer", "Acme", "Amount", "100"),
                Map.of("Date", "2026-11-09", "Customer", " acme ", "Amount", "50"),
                Map.of("Date", "2026-11-17", "Customer", "Globex", "Amount", "250"),
                Map.of("Date", "2026-11-20", "Customer", "", "Amount", "7"));
    }

    private String setUp(User u) throws Exception {
        accounts.activate(UUID.fromString(u.workspaceId()), com.sheetreport.billing.Plan.BUSINESS, null, null);
        String id = call(u, post("/api/recurring-reports"), Map.of("sourceReportId", generate(u), "name", "Acme monthly",
                "recipients", List.of("me@agency.com")), 200).get("id").asText();
        JsonNode d = call(u, put("/api/recurring-reports/" + id), Map.of("name", "Acme monthly", "splitColumn", "Customer",
                "clientRecipients", Map.of("ACME", List.of("AP@acme.com"))), 200);
        assertEquals("Customer", d.get("splitColumn").asText());
        return id;
    }

    @Test void splittingIsABusinessPlanFeature() throws Exception {
        User u = register();
        String id = call(u, post("/api/recurring-reports"), Map.of("sourceReportId", generate(u)), 200).get("id").asText();
        call(u, put("/api/recurring-reports/" + id), Map.of("name", "x", "splitColumn", "Customer"), 402);
        // Saving other settings without a split still works on the free plan.
        call(u, put("/api/recurring-reports/" + id), Map.of("name", "x", "splitColumn", ""), 200);
    }

    @Test void oneUploadBuildsOneReportPerClientAndCountsOnce() throws Exception {
        User u = register();
        String id = setUp(u);
        int usedBefore = call(u, get("/api/billing/usage"), null, 200).get("used").asInt();

        JsonNode run = call(u, post("/api/recurring-reports/" + id + "/run"), Map.of("rows", clientRows()), 200);
        assertEquals(2, run.get("clients").asInt());
        assertEquals(List.of("Globex"), json.convertValue(run.get("clientsWithoutRecipients"), List.class));
        assertTrue(run.get("notes").get(0).asText().startsWith("1 row has no value in \"Customer\""), run.toString());
        assertEquals(usedBefore + 1, call(u, get("/api/billing/usage"), null, 200).get("used").asInt());

        String overall = run.get("reportId").asText();
        assertEquals(407, call(u, get("/api/reports/" + overall), null, 200).get("sections").get(0).get("metrics").get(0).get("value").asInt());

        JsonNode detail = call(u, get("/api/recurring-reports/" + id), null, 200);
        assertEquals(List.of("Date", "Amount", "Customer"), json.convertValue(detail.get("requiredColumns"), List.class));
        assertEquals(2, detail.get("history").size()); // client reports are not separate runs
        JsonNode clients = detail.get("history").get(0).get("clients");
        assertEquals("Acme", clients.get(0).get("name").asText());
        assertEquals(List.of("ap@acme.com"), json.convertValue(clients.get(0).get("recipients"), List.class));
        assertEquals("Globex", clients.get(1).get("name").asText());
        assertEquals(0, clients.get(1).get("recipients").size());
        assertEquals(2, detail.get("clients").size());

        JsonNode acme = call(u, get("/api/reports/" + clients.get(0).get("reportId").asText()), null, 200);
        assertEquals("Acme monthly – Acme", acme.get("title").asText());
        assertEquals(150, acme.get("sections").get(0).get("metrics").get(0).get("value").asInt());
        // The "By customer" chart is dropped from a single client's report; the notes stay.
        assertEquals(List.of("kpi", "notes"), acme.get("sections").findValuesAsText("type"));

        // A client report's send panel shows that client's recipients.
        JsonNode summary = call(u, get("/api/reports/" + clients.get(0).get("reportId").asText() + "/recurring"), null, 200);
        assertEquals("Acme", summary.get("clientName").asText());
        assertEquals(List.of("ap@acme.com"), json.convertValue(summary.get("recipients"), List.class));
        // The main report list doesn't fill up with client reports.
        assertEquals(2, call(u, get("/api/reports"), null, 200).size());
    }

    @Test void sendToAllClientsSkipsClientsWithoutRecipients() throws Exception {
        User u = register();
        String id = setUp(u);
        String overall = call(u, post("/api/recurring-reports/" + id + "/run"), Map.of("rows", clientRows()), 200).get("reportId").asText();
        JsonNode r = call(u, post("/api/reports/" + overall + "/send-clients"), Map.of("message", "Your November report."), 200);
        assertEquals(1, r.get("sent").size());
        assertEquals("Acme", r.get("sent").get(0).get("clientName").asText());
        assertEquals(List.of("ap@acme.com"), json.convertValue(r.get("sent").get(0).get("delivery").get("recipients"), List.class));
        assertEquals(List.of("Globex"), json.convertValue(r.get("skipped"), List.class));

        Path pdf = Files.createTempFile("delivery", ".pdf");
        Files.write(pdf, new byte[]{'%', 'P', 'D', 'F'});
        deliveries.deliver(UUID.fromString(r.get("sent").get(0).get("delivery").get("id").asText()), pdf);
        verify(email).send(eq("ap@acme.com"), eq(u.email()), eq("Acme monthly – Acme"), anyString(), any());
        verify(email, never()).send(eq("me@agency.com"), any(), anyString(), anyString(), any());

        JsonNode detail = call(u, get("/api/recurring-reports/" + id), null, 200);
        assertEquals("SENT", detail.get("history").get(0).get("clients").get(0).get("lastDelivery").get("status").asText());
    }

    @Test void otherWorkspacesCannotSendToTheClients() throws Exception {
        User u = register();
        User other = register();
        String id = setUp(u);
        String overall = call(u, post("/api/recurring-reports/" + id + "/run"), Map.of("rows", clientRows()), 200).get("reportId").asText();
        call(other, post("/api/reports/" + overall + "/send-clients"), Map.of(), 404);
    }

    @Test void rejectsAFileMissingTheClientColumnOrWithTooManyClients() throws Exception {
        User u = register();
        String id = setUp(u);
        var noClient = List.of(Map.<String, Object>of("Date", "2026-11-03", "Amount", "100"));
        JsonNode err = call(u, post("/api/recurring-reports/" + id + "/run"), Map.of("rows", noClient), 400);
        assertTrue(err.toString().contains("Customer"), err.toString());
        var many = java.util.stream.IntStream.range(0, 101)
                .mapToObj(i -> Map.<String, Object>of("Date", "2026-11-03", "Customer", "C" + i, "Amount", "1")).toList();
        err = call(u, post("/api/recurring-reports/" + id + "/run"), Map.of("rows", many), 400);
        assertTrue(err.toString().contains("101 different values"), err.toString());
    }
}
