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
}
