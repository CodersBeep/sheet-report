package com.sheetreport.export;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sheetreport.job.Job;
import com.sheetreport.job.JobService;
import com.sheetreport.report.ReportService;
import com.sheetreport.report.ReportSpecification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Polls the persistent job queue and renders PDF exports, one at a time. */
@Component
@ConditionalOnProperty(name = "app.export.worker-enabled", havingValue = "true", matchIfMissing = true)
public class ExportWorker {

    private static final Logger log = LoggerFactory.getLogger(ExportWorker.class);

    private final JobService jobs;
    private final ExportRepository exports;
    private final ReportService reports;
    private final PdfRenderService renderer;
    private final ExportStorage storage;
    private final ObjectMapper mapper;
    private final com.sheetreport.billing.PlanService plans;
    private final com.sheetreport.recurring.DeliveryService deliveries;

    public ExportWorker(JobService jobs, ExportRepository exports, ReportService reports,
                        PdfRenderService renderer, ExportStorage storage, ObjectMapper mapper,
                        com.sheetreport.billing.PlanService plans, com.sheetreport.recurring.DeliveryService deliveries) {
        this.plans = plans;
        this.deliveries = deliveries;
        this.jobs = jobs; this.exports = exports; this.reports = reports;
        this.renderer = renderer; this.storage = storage; this.mapper = mapper;
    }

    @Scheduled(fixedDelayString = "${app.export.poll-ms:1000}")
    public void poll() {
        jobs.claimNext().ifPresent(this::run);
    }

    void run(Job job) {
        Export export = null;
        UUID deliveryId = null;
        try {
            if (!"PDF_EXPORT".equals(job.getType())) {
                jobs.markFailedPermanently(job.getId(), "Unknown job type " + job.getType());
                return;
            }
            var payload = mapper.readTree(job.getPayload());
            UUID exportId = UUID.fromString(payload.get("exportId").asText());
            if (payload.hasNonNull("deliveryId")) deliveryId = UUID.fromString(payload.get("deliveryId").asText());
            export = exports.findById(exportId).orElse(null);
            if (export == null) { jobs.markFailedPermanently(job.getId(), "Export record missing"); return; }
            export.setStatus("RUNNING");
            export = exports.save(export);

            ReportSpecification spec = reports.getReportUnscoped(export.getReportVersionId().toString());
            if (spec == null) { fail(job, export, deliveryId, "The report no longer exists.", false); return; }

            Path html = Files.createTempFile("sheet-report-", ".html");
            try {
                boolean mark = reports.workspaceOf(export.getReportVersionId().toString()).map(plans::watermarked).orElse(true);
                Files.writeString(html, reports.toHtml(spec, mark));
                String key = export.getId() + ".pdf";
                renderer.renderToPdf(html, storage.resolve(key));
                export.setStorageKey(key);
                export.setStatus("COMPLETED");
                export.setErrorMessage(null);
                exports.save(export);
                jobs.markComplete(job.getId());
                if (deliveryId != null) deliveries.deliver(deliveryId, storage.resolve(key));
            } finally {
                Files.deleteIfExists(html);
            }
        } catch (PdfRenderService.RenderException e) {
            fail(job, export, deliveryId, e.getMessage(), e.isRetryable());
        } catch (Exception e) {
            log.error("Export job {} failed unexpectedly", job.getId(), e);
            fail(job, export, deliveryId, "Unexpected error while generating the PDF.", true);
        }
    }

    private void fail(Job job, Export export, UUID deliveryId, String message, boolean retryable) {
        Job updated = retryable ? jobs.markFailed(job.getId(), message) : jobs.markFailedPermanently(job.getId(), message);
        boolean willRetry = Job.STATUS_PENDING.equals(updated.getStatus());
        if (deliveryId != null && !willRetry) deliveries.failed(deliveryId, message);
        if (export == null) return;
        export.setStatus(willRetry ? "PENDING" : "FAILED");
        export.setErrorMessage(willRetry ? "Attempt " + job.getAttempts() + " failed, retrying: " + message : message);
        exports.save(export);
    }
}
