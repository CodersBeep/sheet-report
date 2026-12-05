package com.sheetreport.ingestion;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class FileUploadResponse {
    private UUID workspaceId;
    private String fileName;
    private long fileSize;
    private List<String> headers;
    private List<Map<String, Object>> rows;
    private int totalRows;
    private int totalColumns;
    private List<String> warnings;
}
