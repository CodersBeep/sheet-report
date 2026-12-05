package com.sheetreport.auth;

import com.sheetreport.billing.Plan;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

/** Public access to a workspace's subscription state (the repositories themselves are package-private). */
@Service
public class WorkspaceAccounts {

    private final WorkspaceRepository workspaces;

    WorkspaceAccounts(WorkspaceRepository workspaces) { this.workspaces = workspaces; }

    public Plan planOf(UUID workspaceId) {
        return workspaces.findById(workspaceId).map(w -> Plan.fromString(w.getPlan())).orElse(Plan.FREE);
    }

    public Optional<String> stripeCustomerOf(UUID workspaceId) {
        return workspaces.findById(workspaceId).map(WorkspaceEntity::getStripeCustomerId);
    }

    @Transactional
    public void activate(UUID workspaceId, Plan plan, String customerId, String subscriptionId) {
        workspaces.findById(workspaceId).ifPresent(w -> {
            w.setPlan(plan.name());
            if (customerId != null) w.setStripeCustomerId(customerId);
            if (subscriptionId != null) w.setStripeSubscriptionId(subscriptionId);
            workspaces.save(w);
        });
    }

    /** A subscription ended or lapsed: drop back to FREE but keep the customer so they can resubscribe. */
    @Transactional
    public void downgradeByCustomer(String customerId) {
        workspaces.findByStripeCustomerId(customerId).ifPresent(w -> {
            w.setPlan(Plan.FREE.name());
            w.setStripeSubscriptionId(null);
            workspaces.save(w);
        });
    }

    @Transactional
    public void changePlanByCustomer(String customerId, Plan plan, String subscriptionId) {
        workspaces.findByStripeCustomerId(customerId).ifPresent(w -> {
            w.setPlan(plan.name());
            w.setStripeSubscriptionId(subscriptionId);
            workspaces.save(w);
        });
    }
}
