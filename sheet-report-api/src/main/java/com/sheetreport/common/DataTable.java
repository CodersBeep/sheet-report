package com.sheetreport.common;

import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class DataTable {
    private List<String> headers;
    private List<Map<String, Object>> rows;
    /** Non-fatal notes from parsing (renamed headers, skipped cells, ...), shown to the user. */
    @Builder.Default
    private List<String> warnings = new java.util.ArrayList<>();
}
