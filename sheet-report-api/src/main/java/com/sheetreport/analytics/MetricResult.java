package com.sheetreport.analytics;

import java.math.BigDecimal;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class MetricResult {
    private String name;
    private BigDecimal value;
    private String unit;
}
