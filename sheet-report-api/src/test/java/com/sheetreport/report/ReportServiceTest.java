package com.sheetreport.report;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class ReportServiceTest {

    @Test
    public void testConstructReport() {
        ReportService service = new ReportService();
        java.util.UUID ws = java.util.UUID.randomUUID();

        ReportSpecification spec = ReportSpecification.builder()
                .title("Test Report")
                .theme("default")
                .sections(List.of(
                        ReportSpecification.Section.builder()
                                .type("kpi")
                                .title("KPI Section")
                                .dataPoints(List.of("Total Revenue"))
                                .build(),
                        ReportSpecification.Section.builder()
                                .type("chart")
                                .title("Revenue Chart")
                                .chartType("LINE")
                                .dataPoints(List.of("Revenue"))
                                .build(),
                        ReportSpecification.Section.builder()
                                .type("summary")
                                .title("Summary Section")
                                .build()
                ))
                .build();

        String id = service.createReport(ws, spec);
        assertNotNull(id);

        ReportSpecification retrieved = service.getReport(ws, id);
        assertNotNull(retrieved);
        assertEquals("Test Report", retrieved.getTitle());
        assertEquals(3, retrieved.getSections().size());
    }
}
