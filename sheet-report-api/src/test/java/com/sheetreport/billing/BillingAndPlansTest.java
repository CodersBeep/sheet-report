package com.sheetreport.billing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sheetreport.report.ReportService;
import com.sheetreport.report.ReportSpecification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(BillingAndPlansTest.FakeStripe.class)
class BillingAndPlansTest {

    static final List<Map<String, String>> stripeCalls = new ArrayList<>();
    static final List<String> stripePaths = new ArrayList<>();

    @TestConfiguration
    static class FakeStripe {
        @Bean @Primary StripeClient fakeStripe(ObjectMapper m) {
            return (path, form) -> {
                stripePaths.add(path);
                stripeCalls.add(form);
                return m.createObjectNode().put("url", "https://stripe.test/session/" + path.hashCode());
            };
        }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private record User(String token, String workspaceId, String email) { }

    @BeforeEach void reset() { stripeCalls.clear(); stripePaths.clear(); }

    private User register() throws Exception {
        String email = "b-" + UUID.randomUUID() + "@example.com";
        String res = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", "correct horse battery"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode n = json.readTree(res);
        return new User(n.get("token").asText(), n.get("workspaceId").asText(), email);
    }

    private MockHttpServletRequestBuilder as(User u, MockHttpServletRequestBuilder b) { return b.header("Authorization", "Bearer " + u.token()); }

    private int generate(User u) throws Exception {
        return mvc.perform(as(u, post("/api/reports/generate").contentType(MediaType.APPLICATION_JSON)
                .content("{\"spec\":{\"title\":\"R\",\"sections\":[]},\"rows\":[]}"))).andReturn().getResponse().getStatus();
    }

    private JsonNode usage(User u) throws Exception {
        return json.readTree(mvc.perform(as(u, get("/api/billing/usage"))).andReturn().getResponse().getContentAsString());
    }

    private static String sign(String payload, long timestamp, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8)));
    }

    private int webhook(String payload, String header) throws Exception {
        MockHttpServletRequestBuilder b = post("/api/billing/webhook").contentType(MediaType.APPLICATION_JSON).content(payload);
        if (header != null) b.header("Stripe-Signature", header);
        return mvc.perform(b).andReturn().getResponse().getStatus();
    }

    private String checkoutCompleted(User u, String plan, String customer) throws Exception {
        return json.writeValueAsString(Map.of("type", "checkout.session.completed", "data", Map.of("object", Map.of(
                "customer", customer, "subscription", "sub_" + customer, "client_reference_id", u.workspaceId(),
                "metadata", Map.of("workspace_id", u.workspaceId(), "plan", plan)))));
    }

    // ---- limits ----------------------------------------------------------------------------------------

    @Test void freePlanStopsAtThreeReportsThenUpgradeRaisesTheLimit() throws Exception {
        User u = register();
        assertEquals("FREE", usage(u).get("plan").asText());
        for (int i = 0; i < 3; i++) assertEquals(200, generate(u));
        assertEquals(402, generate(u)); // payment required
        JsonNode before = usage(u);
        assertEquals(3, before.get("used").asInt());
        assertEquals(3, before.get("limit").asInt());

        String payload = checkoutCompleted(u, "PRO", "cus_" + UUID.randomUUID());
        assertEquals(200, webhook(payload, sign(payload, System.currentTimeMillis() / 1000, "whsec_test_secret")));
        assertEquals("PRO", usage(u).get("plan").asText());
        assertEquals(50, usage(u).get("limit").asInt());
        assertEquals(200, generate(u));
    }

    @Test void oneWorkspacesUsageNeverCountsAgainstAnother() throws Exception {
        User a = register();
        User b = register();
        for (int i = 0; i < 3; i++) generate(a);
        assertEquals(402, generate(a));
        assertEquals(200, generate(b));
        assertEquals(1, usage(b).get("used").asInt());
    }

    @Test void cancelledSubscriptionDropsBackToFree() throws Exception {
        User u = register();
        String customer = "cus_" + UUID.randomUUID();
        String up = checkoutCompleted(u, "BUSINESS", customer);
        assertEquals(200, webhook(up, sign(up, System.currentTimeMillis() / 1000, "whsec_test_secret")));
        assertEquals(250, usage(u).get("limit").asInt());

        String del = json.writeValueAsString(Map.of("type", "customer.subscription.deleted", "data", Map.of("object", Map.of("customer", customer))));
        assertEquals(200, webhook(del, sign(del, System.currentTimeMillis() / 1000, "whsec_test_secret")));
        assertEquals("FREE", usage(u).get("plan").asText());
    }

    // ---- webhook security ------------------------------------------------------------------------------

    @Test void webhookRejectsMissingWrongStaleAndTamperedSignatures() throws Exception {
        User u = register();
        String payload = checkoutCompleted(u, "BUSINESS", "cus_" + UUID.randomUUID());
        long now = System.currentTimeMillis() / 1000;
        assertEquals(400, webhook(payload, null));
        assertEquals(400, webhook(payload, sign(payload, now, "some_other_secret")));
        assertEquals(400, webhook(payload, sign(payload, now - 3600, "whsec_test_secret"))); // replayed old event
        assertEquals(400, webhook(payload.replace("BUSINESS", "PRO"), sign(payload, now, "whsec_test_secret"))); // body changed
        assertEquals("FREE", usage(u).get("plan").asText()); // none of the attempts upgraded anything
    }

    // ---- checkout & portal ----------------------------------------------------------------------------

    @Test void checkoutBindsTheSessionToTheCallersWorkspaceAndChosenPrice() throws Exception {
        User u = register();
        String res = mvc.perform(as(u, post("/api/billing/checkout").contentType(MediaType.APPLICATION_JSON).content("{\"plan\":\"PRO\"}")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(json.readTree(res).get("url").asText().startsWith("https://stripe.test/"));
        Map<String, String> form = stripeCalls.get(0);
        assertEquals("price_pro_test", form.get("line_items[0][price]"));
        assertEquals(u.workspaceId(), form.get("metadata[workspace_id]"));
        assertEquals(u.email(), form.get("customer_email"));
        assertEquals("http://app.test/billing?checkout=success", form.get("success_url"));
        mvc.perform(as(u, post("/api/billing/checkout").contentType(MediaType.APPLICATION_JSON).content("{\"plan\":\"FREE\"}")))
                .andExpect(status().isBadRequest());
    }

    @Test void portalNeedsAnExistingSubscription() throws Exception {
        User u = register();
        mvc.perform(as(u, post("/api/billing/portal"))).andExpect(status().isConflict());
        String payload = checkoutCompleted(u, "PRO", "cus_portal");
        webhook(payload, sign(payload, System.currentTimeMillis() / 1000, "whsec_test_secret"));
        mvc.perform(as(u, post("/api/billing/portal"))).andExpect(status().isOk());
        assertEquals("cus_portal", stripeCalls.get(stripeCalls.size() - 1).get("customer"));
    }

    @Test void billingRoutesNeedSignInExceptTheSignedWebhook() throws Exception {
        mvc.perform(get("/api/billing/plans")).andExpect(status().isOk()); // public: the pricing page reads it
        mvc.perform(get("/api/billing/usage")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/billing/checkout").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/billing/portal")).andExpect(status().isUnauthorized());
        assertEquals(400, webhook("{}", null)); // reachable without a token, but refused without a valid signature
    }

    // ---- watermark ------------------------------------------------------------------------------------

    @Test void onlyTheFreePlanWatermarksPdfs() {
        ReportService svc = new ReportService();
        ReportSpecification spec = ReportSpecification.builder().title("T").sections(List.of()).build();
        assertTrue(svc.toHtml(spec, true).contains("Made with SheetReport"));
        assertFalse(svc.toHtml(spec, false).contains("Made with SheetReport"));
        assertTrue(Plan.FREE.watermark());
        assertFalse(Plan.PRO.watermark() || Plan.BUSINESS.watermark());
    }

    @Test void numbersUseUsFormattingRegardlessOfServerLocale() {
        Locale old = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            ReportService svc = new ReportService();
            ReportSpecification.Section kpi = ReportSpecification.Section.builder().type("kpi").title("K")
                    .metrics(List.of(com.sheetreport.analytics.MetricResult.builder().name("Total").value(new java.math.BigDecimal("1234567.5")).unit("USD").build())).build();
            String html = svc.toHtml(ReportSpecification.builder().title("T").sections(List.of(kpi)).build());
            assertTrue(html.contains("1,234,567.5"), html);
        } finally { Locale.setDefault(old); }
    }
}
