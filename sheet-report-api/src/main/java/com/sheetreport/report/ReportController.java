package com.sheetreport.report;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;
    private final ReportComposer composer;
    private final com.sheetreport.branding.BrandingService branding;
    private final com.sheetreport.auth.CurrentWorkspace workspace;
    private final com.sheetreport.billing.PlanService plans;
    private final com.sheetreport.auth.EmailVerificationGuard verified;

    public ReportController(ReportService reportService, ReportComposer composer, com.sheetreport.branding.BrandingService branding,
                            com.sheetreport.auth.CurrentWorkspace workspace, com.sheetreport.billing.PlanService plans,
                            com.sheetreport.auth.EmailVerificationGuard verified) {
        this.plans = plans;
        this.verified = verified;
        this.reportService = reportService;
        this.branding = branding;
        this.workspace = workspace;
        this.composer = composer;
    }

    public record GenerateRequest(ReportSpecification spec, java.util.List<java.util.Map<String, Object>> rows) { }

    /** Computes KPI, chart and summary values from the rows, then stores the resulting specification. */
    @PostMapping("/generate")
    public String generate(@RequestBody GenerateRequest request) {
        var table = com.sheetreport.common.DataTable.builder()
                .rows(request.rows() == null ? java.util.List.of() : request.rows()).build();
        var composed = composer.compose(request.spec(), table);
        verified.requireVerified();
        java.util.UUID ws = workspace.id();
        plans.requireQuota(ws);
        composed.setBranding(branding.getBranding(ws.toString()));
        return reportService.createReport(ws, composed);
    }

    @PostMapping
    public String createReport(@RequestBody ReportSpecification spec) {
        verified.requireVerified();
        java.util.UUID ws = workspace.id();
        plans.requireQuota(ws);
        return reportService.createReport(ws, spec);
    }

    @GetMapping
    public java.util.List<ReportService.ReportSummary> list() {
        return reportService.listReports(workspace.id());
    }

    @GetMapping("/{id}")
    public ResponseEntity<ReportSpecification> getReport(@PathVariable String id) {
        ReportSpecification spec = reportService.getReport(workspace.id(), id);
        return spec == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(spec);
    }
}
