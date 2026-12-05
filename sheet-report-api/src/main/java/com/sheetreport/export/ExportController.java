package com.sheetreport.export;

import com.sheetreport.report.ReportService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

@RestController
@RequestMapping("/api/exports")
public class ExportController {

    private final ExportService exportService;
    private final ReportService reportService;
    private final ExportStorage storage;
    private final com.sheetreport.auth.CurrentWorkspace workspace;
    private final com.sheetreport.auth.EmailVerificationGuard verified;

    public ExportController(ExportService exportService, ReportService reportService, ExportStorage storage,
                            com.sheetreport.auth.CurrentWorkspace workspace, com.sheetreport.auth.EmailVerificationGuard verified) {
        this.workspace = workspace;
        this.verified = verified;
        this.exportService = exportService;
        this.reportService = reportService;
        this.storage = storage;
    }

    public record TriggerRequest(UUID reportVersionId) {}

    /** An export is visible only to the workspace that owns its report. */
    private java.util.Optional<Export> owned(UUID id) {
        UUID ws = workspace.id();
        return exportService.find(id).filter(e -> reportService.workspaceOf(e.getReportVersionId().toString()).filter(ws::equals).isPresent());
    }

    @PostMapping
    public ResponseEntity<Export> trigger(@RequestBody TriggerRequest req) {
        verified.requireVerified();
        UUID ws = workspace.id();
        if (req.reportVersionId() == null || reportService.getReport(ws, req.reportVersionId().toString()) == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(exportService.triggerExport(req.reportVersionId(), ws));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Export> status(@PathVariable UUID id) {
        return owned(id).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<?> download(@PathVariable UUID id) {
        var export = owned(id).orElse(null);
        if (export == null) return ResponseEntity.notFound().build();
        if (!"COMPLETED".equals(export.getStatus()) || export.getStorageKey() == null) return ResponseEntity.status(409).build();
        Path file = storage.resolve(export.getStorageKey());
        if (!Files.isRegularFile(file)) return ResponseEntity.status(410).build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=report.pdf")
                .contentType(MediaType.APPLICATION_PDF)
                .body(new FileSystemResource(file));
    }
}
