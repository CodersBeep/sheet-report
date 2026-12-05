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
class RecurringReportTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired DeliveryService deliveries;
    @Autowired RecurringReportRepository recurring;
    @Autowired WorkspaceOwners owners;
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

    @Test void savesTheSetupRerunsWithANewFileAndKeepsHistory() throws Exception {
        User u = register();
        String first = generate(u);
        JsonNode created = call(u, post("/api/recurring-reports"), Map.of("sourceReportId", first, "name", "Acme monthly",
                "recipients", List.of("AP@Acme.com", "cfo@acme.com", "ap@acme.com"), "reminderDay", 1), 200);
        String id = created.get("id").asText();
        assertEquals(List.of("ap@acme.com", "cfo@acme.com"), json.convertValue(created.get("recipients"), List.class));
        assertEquals(List.of("Date", "Amount", "Customer"), json.convertValue(created.get("requiredColumns"), List.class));
        // The saved layout carries no computed numbers, but keeps the user's notes.
        JsonNode layoutKpi = created.get("layout").get("sections").get(0);
        assertNull(layoutKpi.get("metrics"));
        assertEquals("Thanks for your business.", created.get("layout").get("sections").get(2).get("text").asText());
        assertEquals(1, created.get("history").size());

        String second = call(u, post("/api/recurring-reports/" + id + "/run"), Map.of("rows", rows("2026-11")), 200).get("reportId").asText();
        JsonNode report = call(u, get("/api/reports/" + second), null, 200);
        assertEquals("2026-11-03", report.get("periodStart").asText());
        assertEquals(350, report.get("sections").get(0).get("metrics").get(0).get("value").asInt());

        JsonNode detail = call(u, get("/api/recurring-reports/" + id), null, 200);
        assertEquals(2, detail.get("history").size());
        assertEquals(second, detail.get("history").get(0).get("id").asText());
        assertEquals(id, call(u, get("/api/reports/" + second + "/recurring"), null, 200).get("id").asText());
        JsonNode list = call(u, get("/api/recurring-reports"), null, 200);
        assertEquals(2, list.get(0).get("runs").asInt());
    }

    @Test void aTitleWithLastPeriodsDatesFollowsTheNewPeriod() throws Exception {
        User u = register();
        var spec = new java.util.HashMap<>(SPEC);
        spec.put("title", "Invoices Oct 2026");
        String first = call(u, post("/api/reports/generate"), Map.of("spec", spec, "rows", rows("2026-10")), 200).asText();
        assertEquals("Invoices Oct 2026", call(u, get("/api/reports/" + first), null, 200).get("title").asText());
        String id = call(u, post("/api/recurring-reports"), Map.of("sourceReportId", first), 200).get("id").asText();
        String next = call(u, post("/api/recurring-reports/" + id + "/run"), Map.of("rows", rows("2026-11")), 200).get("reportId").asText();
        assertEquals("Invoices Nov 2026", call(u, get("/api/reports/" + next), null, 200).get("title").asText());
    }

        @Test void aNewFileMissingAColumnIsRejectedWithTheColumnNames() throws Exception {
        User u = register();
        String id = call(u, post("/api/recurring-reports"), Map.of("sourceReportId", generate(u)), 200).get("id").asText();
        var bad = List.of(Map.<String, Object>of("Date", "2026-11-03", "Client", "Acme", "Amount", "100"));
        JsonNode err = call(u, post("/api/recurring-reports/" + id + "/run"), Map.of("rows", bad), 400);
        assertTrue(err.toString().contains("\\\"Customer\\\""), err.toString());
    }

    @Test void validatesRecipientsAndReminderDay() throws Exception {
        User u = register();
        String report = generate(u);
        call(u, post("/api/recurring-reports"), Map.of("sourceReportId", report, "recipients", List.of("not-an-email")), 400);
        call(u, post("/api/recurring-reports"), Map.of("sourceReportId", report, "reminderDay", 31), 400);
        var many = java.util.stream.IntStream.range(0, 11).mapToObj(i -> "p" + i + "@acme.com").toList();
        call(u, post("/api/recurring-reports"), Map.of("sourceReportId", report, "recipients", many), 400);
    }

    @Test void otherWorkspacesCannotSeeOrUseIt() throws Exception {
        User owner = register();
        User other = register();
        String report = generate(owner);
        String id = call(owner, post("/api/recurring-reports"), Map.of("sourceReportId", report, "recipients", List.of("a@acme.com")), 200).get("id").asText();
        call(other, get("/api/recurring-reports/" + id), null, 404);
        call(other, post("/api/recurring-reports/" + id + "/run"), Map.of("rows", rows("2026-11")), 404);
        call(other, put("/api/recurring-reports/" + id), Map.of("name", "x"), 404);
        call(other, delete("/api/recurring-reports/" + id), null, 404);
        call(other, post("/api/recurring-reports"), Map.of("sourceReportId", report), 404);
        call(other, post("/api/reports/" + report + "/send"), Map.of("recipients", List.of("x@evil.com")), 404);
        assertEquals(0, call(other, get("/api/recurring-reports"), null, 200).size());
    }

    @Test void sendingQueuesADeliveryAndEmailsThePdfWithRepliesToTheOwner() throws Exception {
        User u = register();
        String report = generate(u);
        call(u, post("/api/reports/" + report + "/send"), Map.of(), 400); // no recipients yet
        call(u, post("/api/recurring-reports"), Map.of("sourceReportId", report, "recipients", List.of("ap@acme.com", "cfo@acme.com")), 200);

        JsonNode d = call(u, post("/api/reports/" + report + "/send"), Map.of("message", "Hi team, here is October."), 200);
        assertEquals("PENDING", d.get("status").asText());
        assertEquals(2, d.get("recipients").size());

        Path pdf = Files.createTempFile("delivery", ".pdf");
        Files.write(pdf, new byte[]{'%', 'P', 'D', 'F'});
        deliveries.deliver(UUID.fromString(d.get("id").asText()), pdf);

        var body = ArgumentCaptor.forClass(String.class);
        var file = ArgumentCaptor.forClass(EmailSender.Attachment.class);
        verify(email).send(eq("ap@acme.com"), eq(u.email()), eq("Acme monthly"), body.capture(), file.capture());
        verify(email).send(eq("cfo@acme.com"), eq(u.email()), eq("Acme monthly"), anyString(), any());
        assertTrue(body.getValue().startsWith("Hi team, here is October."));
        assertTrue(body.getValue().contains("covering Oct 3, 2026 to Oct 17, 2026"), body.getValue());
        assertTrue(body.getValue().contains("Sent by Pat Owner"));
        assertEquals("Acme monthly.pdf", file.getValue().fileName());
        assertEquals("application/pdf", file.getValue().contentType());

        JsonNode list = call(u, get("/api/reports/" + report + "/deliveries"), null, 200);
        assertEquals("SENT", list.get(0).get("status").asText());
        assertNotNull(list.get(0).get("sentAt"));
    }

    @Test void aFailedPdfMarksTheDeliveryFailed() throws Exception {
        User u = register();
        String report = generate(u);
        String id = call(u, post("/api/reports/" + report + "/send"), Map.of("recipients", List.of("ap@acme.com")), 200).get("id").asText();
        deliveries.failed(UUID.fromString(id), "Chrome not found.");
        JsonNode list = call(u, get("/api/reports/" + report + "/deliveries"), null, 200);
        assertEquals("FAILED", list.get(0).get("status").asText());
        assertTrue(list.get(0).get("errorMessage").asText().contains("Chrome not found."));
        verify(email, never()).send(anyString(), any(), anyString(), anyString(), any());
    }

    @Test void remindersGoOutOnceOnTheChosenDay() throws Exception {
        User u = register();
        String id = call(u, post("/api/recurring-reports"), Map.of("sourceReportId", generate(u), "name", "Acme monthly", "reminderDay", 5), 200).get("id").asText();
        Clock fifth = Clock.fixed(Instant.parse("2026-12-05T09:00:00Z"), ZoneOffset.UTC);
        Clock sixth = Clock.fixed(Instant.parse("2026-12-06T09:00:00Z"), ZoneOffset.UTC);

        new ReminderScheduler(recurring, owners, email, "https://app.test/", sixth).sendDue();
        verify(email, never()).send(eq(u.email()), eq("Time to update Acme monthly"), anyString());

        var scheduler = new ReminderScheduler(recurring, owners, email, "https://app.test/", fifth);
        scheduler.sendDue();
        scheduler.sendDue(); // hourly runs on the same day send once
        var body = ArgumentCaptor.forClass(String.class);
        verify(email, times(1)).send(eq(u.email()), eq("Time to update Acme monthly"), body.capture());
        assertTrue(body.getValue().contains("https://app.test/recurring/" + id), body.getValue());
    }

    @Test void layoutDropsComputedValuesAndListsEveryColumnUsed() {
        var spec = ReportSpecification.builder().title("T").periodColumn("Date").currency("USD").sections(List.of(
                ReportSpecification.Section.builder().type("kpi").title("K").dataPoints(List.of("Ignored"))
                        .revenueColumn("Revenue").costColumn("Cost").metrics(List.of()).build(),
                ReportSpecification.Section.builder().type("chart").title("C").dataPoints(List.of("Month", "Sales")).build(),
                ReportSpecification.Section.builder().type("table").title("Tb").groupBy("Region").measures(List.of("Revenue", "Hours"))
                        .labels(List.of("East")).totals(List.of()).build(),
                ReportSpecification.Section.builder().type("summary").title("S").text("Computed sentence.").build())).build();
        var layout = RecurringReportService.layoutOf(spec);
        assertNull(layout.getSections().get(0).getMetrics());
        assertNull(layout.getSections().get(2).getLabels());
        assertNull(layout.getSections().get(3).getText());
        assertEquals(List.of("Date", "Revenue", "Cost", "Month", "Sales", "Region", "Hours"),
                List.copyOf(RecurringReportService.requiredColumns(layout)));
    }
}
