package com.sheetreport.profiling.model;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ColumnProfile {
    private String columnName;
    private DataType dataType;
    private long missingCount;
    private long duplicateCount;
    private boolean isDimension;
    private boolean isMeasure;
    private String suggestedBusinessMeaning;
}
