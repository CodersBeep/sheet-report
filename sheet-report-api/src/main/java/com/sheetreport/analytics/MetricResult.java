package com.sheetreport.analytics;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MetricResult {
    private String name;
    private BigDecimal value;
    private String unit;
    // Period comparison (KPI sections with compare=true). Null when there is no previous period to compare with.
    private BigDecimal previousValue;
    private BigDecimal change; // relative % change for amounts; percentage-point difference when unit is "%"
    private String changeUnit; // "%" or "pts"
}
