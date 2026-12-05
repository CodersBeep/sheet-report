package com.sheetreport.export;

import com.sheetreport.job.Job;
import com.sheetreport.job.JobService;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class ExportService {

    private final ExportRepository exportRepo;
    private final JobService jobService;

    public ExportService(ExportRepository exportRepo, JobService jobService) {
        this.exportRepo = exportRepo;
        this.jobService = jobService;
    }

    public Export triggerExport(UUID reportVersionId, UUID workspaceId) {
        return triggerExport(reportVersionId, workspaceId, null);
    }

    /** @param deliveryId when set, the worker emails the finished PDF for this delivery. */
    public Export triggerExport(UUID reportVersionId, UUID workspaceId, UUID deliveryId) {
        Export e = new Export();
        e.setReportVersionId(reportVersionId);
        e.setStatus("PENDING");
        Export saved = exportRepo.save(e);
        String payload = "{\"exportId\":\"" + saved.getId() + "\""
                + (deliveryId == null ? "" : ",\"deliveryId\":\"" + deliveryId + "\"") + "}";
        jobService.enqueue("PDF_EXPORT", payload, workspaceId);
        return saved;
    }

    public java.util.Optional<Export> find(UUID id) { return exportRepo.findById(id); }

    public Export getStatus(UUID id) {
        return exportRepo.findById(id).orElseThrow(() -> new RuntimeException("Export not found"));
    }

    public String getDownloadLink(UUID id) {
        Export e = getStatus(id);
        if (!"COMPLETED".equals(e.getStatus())) return null;
        return "/downloads/" + e.getStorageKey();
    }
}