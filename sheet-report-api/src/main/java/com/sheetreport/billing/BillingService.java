package com.sheetreport.billing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sheetreport.auth.WorkspaceAccounts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Stripe Checkout, customer portal and webhook handling. Stays dormant (503) until Stripe keys are configured. */
@Service
public class BillingService {

    private static final Logger log = LoggerFactory.getLogger(BillingService.class);
    private static final long TOLERANCE_SECONDS = 300;

    private final StripeClient stripe;
    private final WorkspaceAccounts accounts;
    private final ObjectMapper mapper;
    private final String webhookSecret;
    private final String pricePro;
    private final String priceBusiness;
    private final String returnUrl;

    public BillingService(StripeClient stripe, WorkspaceAccounts accounts, ObjectMapper mapper,
                          @Value("${app.billing.stripe-webhook-secret:}") String webhookSecret,
                          @Value("${app.billing.price-pro:}") String pricePro,
                          @Value("${app.billing.price-business:}") String priceBusiness,
                          @Value("${app.billing.return-url:http://localhost:4200}") String returnUrl) {
        this.stripe = stripe; this.accounts = accounts; this.mapper = mapper;
        this.webhookSecret = webhookSecret; this.pricePro = pricePro; this.priceBusiness = priceBusiness;
        this.returnUrl = returnUrl;
    }

    public boolean configured() { return !pricePro.isBlank() && !priceBusiness.isBlank() && !webhookSecret.isBlank(); }

    public String checkoutUrl(UUID workspaceId, String email, Plan plan) {
        if (plan == Plan.FREE) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose Pro or Business.");
        String price = plan == Plan.PRO ? pricePro : priceBusiness;
        if (price.isBlank()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Billing is not set up yet.");
        Map<String, String> form = new HashMap<>();
        form.put("mode", "subscription");
        form.put("line_items[0][price]", price);
        form.put("line_items[0][quantity]", "1");
        form.put("success_url", returnUrl + "/billing?checkout=success");
        form.put("cancel_url", returnUrl + "/billing?checkout=cancelled");
        form.put("client_reference_id", workspaceId.toString());
        form.put("metadata[workspace_id]", workspaceId.toString());
        form.put("metadata[plan]", plan.name());
        form.put("subscription_data[metadata][workspace_id]", workspaceId.toString());
        form.put("subscription_data[metadata][plan]", plan.name());
        accounts.stripeCustomerOf(workspaceId).filter(c -> c != null && !c.isBlank())
                .ifPresentOrElse(c -> form.put("customer", c), () -> form.put("customer_email", email));
        JsonNode session = stripe.post("/v1/checkout/sessions", form);
        return session.path("url").asText();
    }

    public String portalUrl(UUID workspaceId) {
        String customer = accounts.stripeCustomerOf(workspaceId).filter(c -> c != null && !c.isBlank())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "No subscription to manage yet."));
        JsonNode session = stripe.post("/v1/billing_portal/sessions",
                Map.of("customer", customer, "return_url", returnUrl + "/billing"));
        return session.path("url").asText();
    }

    // ---- webhooks ---------------------------------------------------------------------------------------

    /** Verifies the Stripe-Signature header (HMAC-SHA256 over "timestamp.payload") and applies the event. */
    public void handleWebhook(String payload, String signatureHeader) {
        if (webhookSecret.isBlank()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Billing is not set up yet.");
        if (!validSignature(payload, signatureHeader, System.currentTimeMillis() / 1000)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid signature.");
        }
        try {
            JsonNode event = mapper.readTree(payload);
            JsonNode obj = event.path("data").path("object");
            switch (event.path("type").asText()) {
                case "checkout.session.completed" -> {
                    String ws = obj.path("metadata").path("workspace_id").asText(obj.path("client_reference_id").asText(""));
                    Plan plan = Plan.fromString(obj.path("metadata").path("plan").asText(null));
                    if (!ws.isBlank() && plan != Plan.FREE) {
                        accounts.activate(UUID.fromString(ws), plan, textOrNull(obj, "customer"), textOrNull(obj, "subscription"));
                    }
                }
                case "customer.subscription.updated" -> {
                    String status = obj.path("status").asText();
                    String customer = obj.path("customer").asText("");
                    if (status.equals("active") || status.equals("trialing")) {
                        Plan plan = Plan.fromString(obj.path("metadata").path("plan").asText(null));
                        if (plan != Plan.FREE) accounts.changePlanByCustomer(customer, plan, textOrNull(obj, "id"));
                    } else if (status.equals("canceled") || status.equals("unpaid") || status.equals("incomplete_expired")) {
                        accounts.downgradeByCustomer(customer);
                    }
                }
                case "customer.subscription.deleted" -> accounts.downgradeByCustomer(obj.path("customer").asText(""));
                default -> { /* other events are acknowledged and ignored */ }
            }
        } catch (IllegalArgumentException | com.fasterxml.jackson.core.JsonProcessingException e) {
            log.warn("Ignoring malformed Stripe event: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Malformed event.");
        }
    }

    boolean validSignature(String payload, String header, long nowSeconds) {
        if (header == null) return false;
        long timestamp = -1;
        java.util.List<String> signatures = new java.util.ArrayList<>();
        for (String part : header.split(",")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length != 2) continue;
            if (kv[0].equals("t")) { try { timestamp = Long.parseLong(kv[1]); } catch (NumberFormatException ignored) { return false; } }
            else if (kv[0].equals("v1")) signatures.add(kv[1]);
        }
        if (timestamp < 0 || signatures.isEmpty() || Math.abs(nowSeconds - timestamp) > TOLERANCE_SECONDS) return false;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8));
            String expectedHex = java.util.HexFormat.of().formatHex(expected);
            for (String s : signatures) {
                if (MessageDigest.isEqual(expectedHex.getBytes(StandardCharsets.UTF_8), s.getBytes(StandardCharsets.UTF_8))) return true;
            }
            return false;
        } catch (java.security.GeneralSecurityException e) {
            return false;
        }
    }

    private static String textOrNull(JsonNode n, String field) {
        JsonNode v = n.path(field);
        return v.isMissingNode() || v.isNull() || v.asText().isBlank() ? null : v.asText();
    }
}
