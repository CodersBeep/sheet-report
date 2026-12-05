package com.sheetreport.billing;

import com.sheetreport.auth.CurrentWorkspace;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/billing")
public class BillingController {

    public record CheckoutRequest(String plan) { }
    public record PlanInfo(String id, String label, int priceCentsPerMonth, int reportsPerMonth, boolean watermark) { }

    private final BillingService billing;
    private final PlanService plans;
    private final CurrentWorkspace workspace;

    public BillingController(BillingService billing, PlanService plans, CurrentWorkspace workspace) {
        this.billing = billing; this.plans = plans; this.workspace = workspace;
    }

    @GetMapping("/usage")
    public PlanService.Usage usage() { return plans.usage(workspace.id()); }

    @GetMapping("/plans")
    public Map<String, Object> plans() {
        List<PlanInfo> list = java.util.Arrays.stream(Plan.values())
                .map(p -> new PlanInfo(p.name(), p.label(), p.priceCentsPerMonth(), p.reportsPerMonth(), p.watermark())).toList();
        return Map.of("plans", list, "billingEnabled", billing.configured());
    }

    @PostMapping("/checkout")
    public Map<String, String> checkout(@RequestBody CheckoutRequest req, @AuthenticationPrincipal Jwt jwt) {
        return Map.of("url", billing.checkoutUrl(workspace.id(), jwt.getClaimAsString("email"), Plan.fromString(req.plan())));
    }

    @PostMapping("/portal")
    public Map<String, String> portal() { return Map.of("url", billing.portalUrl(workspace.id())); }

    /** Called by Stripe, not by users: authenticated by its signature rather than a token. */
    @PostMapping("/webhook")
    public void webhook(@RequestBody String payload, @RequestHeader(value = "Stripe-Signature", required = false) String signature) {
        billing.handleWebhook(payload, signature);
    }
}
