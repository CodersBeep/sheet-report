package com.sheetreport.export;

import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/exports")
public class ExportController {

    private final ExportService exportService;

    public ExportController(ExportService exportService) { this.exportService = exportService; }

    @PostMapping
    public Export trigger(@RequestBody TriggerRequest req) {
        return exportService.triggerExport(req.reportVersionId(), req.workspaceId());
    }

    @GetMapping("/{id}")
    public Export status(@PathVariable UUID id) {
        return exportService.getStatus(id);
    }

    public record TriggerRequest(UUID reportVersionId, UUID workspaceId) {}
}