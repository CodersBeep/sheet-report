package com.sheetreport.recurring;

import com.sheetreport.auth.CurrentWorkspace;
import com.sheetreport.auth.EmailVerificationGuard;
import com.sheetreport.billing.PlanService;
import com.sheetreport.branding.BrandingService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class RecurringReportController {

    public record CreateRequest(String sourceReportId, String name, List<String> recipients, Integer reminderDay) { }
    public record UpdateRequest(String name, List<String> recipients, Integer reminderDay,
                                String splitColumn, Map<String, List<String>> clientRecipients) { }
    public record RunRequest(List<Map<String, Object>> rows) { }
    public record SendRequest(List<String> recipients, String message) { }
    public record SendClientsRequest(String message) { }

    private final RecurringReportService service;
    private final DeliveryService deliveries;
    private final CurrentWorkspace workspace;
    private final EmailVerificationGuard verified;
    private final PlanService plans;
    private final BrandingService branding;

    public RecurringReportController(RecurringReportService service, DeliveryService deliveries, CurrentWorkspace workspace,
                                     EmailVerificationGuard verified, PlanService plans, BrandingService branding) {
        this.service = service;
        this.deliveries = deliveries;
        this.workspace = workspace;
        this.verified = verified;
        this.plans = plans;
        this.branding = branding;
    }

    @GetMapping("/api/recurring-reports")
    public List<RecurringReportService.Summary> list() {
        return service.list(workspace.id());
    }

    @PostMapping("/api/recurring-reports")
    public RecurringReportService.Detail create(@RequestBody CreateRequest r) {
        return service.create(workspace.id(), r.sourceReportId(), r.name(), r.recipients(), r.reminderDay());
    }

    @GetMapping("/api/recurring-reports/{id}")
    public RecurringReportService.Detail get(@PathVariable UUID id) {
        return service.detail(workspace.id(), id);
    }

    @PutMapping("/api/recurring-reports/{id}")
    public RecurringReportService.Detail update(@PathVariable UUID id, @RequestBody UpdateRequest r) {
        return service.update(workspace.id(), id, r.name(), r.recipients(), r.reminderDay(), r.splitColumn(), r.clientRecipients());
    }

    @DeleteMapping("/api/recurring-reports/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        service.delete(workspace.id(), id);
        return ResponseEntity.noContent().build();
    }

    /** Rebuilds the report from a new file's rows with the saved layout. */
    @PostMapping("/api/recurring-reports/{id}/run")
    public RecurringReportService.RunResult run(@PathVariable UUID id, @RequestBody RunRequest r) {
        verified.requireVerified();
        UUID ws = workspace.id();
        service.find(ws, id); // 404 before spending quota
        plans.requireQuota(ws);
        return service.run(ws, id, r.rows(), branding.getBranding(ws.toString()));
    }

    /** The recurring report a saved report belongs to; 204 when it has none. */
    @GetMapping("/api/reports/{reportId}/recurring")
    public ResponseEntity<RecurringReportService.Summary> forReport(@PathVariable String reportId) {
        return service.forReport(workspace.id(), reportId).map(ResponseEntity::ok).orElse(ResponseEntity.noContent().build());
    }

    @PostMapping("/api/reports/{reportId}/send")
    public DeliveryService.DeliveryView send(@PathVariable String reportId, @RequestBody(required = false) SendRequest r) {
        verified.requireVerified();
        return deliveries.request(workspace.id(), reportId, r == null ? null : r.recipients(), r == null ? null : r.message());
    }

    /** Sends each client report of a split run to that client's recipients. */
    @PostMapping("/api/reports/{reportId}/send-clients")
    public DeliveryService.ClientSendResult sendClients(@PathVariable String reportId, @RequestBody(required = false) SendClientsRequest r) {
        verified.requireVerified();
        return deliveries.requestForClients(workspace.id(), reportId, r == null ? null : r.message());
    }

    @GetMapping("/api/reports/{reportId}/deliveries")
    public List<DeliveryService.DeliveryView> deliveries(@PathVariable String reportId) {
        return deliveries.list(workspace.id(), reportId);
    }
}
