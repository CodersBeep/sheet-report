package com.sheetreport.ingestion;

import com.sheetreport.common.DataTable;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}/datasets")
@RequiredArgsConstructor
public class IngestionController {

    private final IngestionService ingestionService;

    @PostMapping("/upload")
    public ResponseEntity<?> uploadDataset(
            @PathVariable("workspaceId") UUID workspaceId,
            @RequestParam("file") MultipartFile file) {
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "File is empty"));
        }

        try {
            DataTable dataTable = ingestionService.parseFile(file);
            FileUploadResponse response = FileUploadResponse.builder()
                    .workspaceId(workspaceId)
                    .fileName(file.getOriginalFilename())
                    .fileSize(file.getSize())
                    .headers(dataTable.getHeaders())
                    .rows(dataTable.getRows())
                    .totalRows(dataTable.getRows() != null ? dataTable.getRows().size() : 0)
                    .totalColumns(dataTable.getHeaders() != null ? dataTable.getHeaders().size() : 0)
                    .build();

            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Failed to process file: " + e.getMessage()));
        }
    }
}
