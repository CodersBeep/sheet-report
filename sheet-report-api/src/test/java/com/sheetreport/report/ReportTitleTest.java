package com.sheetreport.report;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReportTitleTest {

    @Test void replacesAWrittenPeriodWithThePlaceholder() {
        assertEquals("Invoices {period}", ReportTitle.withPlaceholder("Invoices Jan-Aug 2026"));
        assertEquals("Invoices {period}", ReportTitle.withPlaceholder("Invoices Jan–Aug 2026"));
        assertEquals("Sales {period} review", ReportTitle.withPlaceholder("Sales January 2026 review"));
        assertEquals("Branch sales {period}", ReportTitle.withPlaceholder("Branch sales Q3 2026"));
        assertEquals("Report {period}", ReportTitle.withPlaceholder("Report 2025 to 2026"));
        assertEquals("Report ({period})", ReportTitle.withPlaceholder("Report (Sep 2026)"));
        assertEquals("Hours {period}", ReportTitle.withPlaceholder("Hours Jan - Mar"));
    }

    @Test void leavesTitlesWithoutAPeriodAlone() {
        assertEquals("Acme monthly", ReportTitle.withPlaceholder("Acme monthly"));
        assertEquals("May Foods report", ReportTitle.withPlaceholder("May Foods report"));
        assertEquals("Marketing spend", ReportTitle.withPlaceholder("Marketing spend"));
        assertEquals("Invoices {period}", ReportTitle.withPlaceholder("Invoices {period}"));
    }

    @Test void fillsInThePeriod() {
        assertEquals("Invoices Sep 2026", ReportTitle.resolve("Invoices {period}", "2026-09-01", "2026-09-28"));
        assertEquals("Invoices Jan–Sep 2026", ReportTitle.resolve("Invoices {period}", "2026-01-02", "2026-09-28"));
        assertEquals("Invoices Nov 2025 – Feb 2026", ReportTitle.resolve("Invoices {period}", "2025-11-03", "2026-02-10"));
        assertEquals("Plain title", ReportTitle.resolve("Plain title", "2026-01-02", "2026-09-28"));
    }

    @Test void dropsThePlaceholderWhenThereAreNoDates() {
        assertEquals("Invoices", ReportTitle.resolve("Invoices {period}", null, null));
        assertEquals("Invoices", ReportTitle.resolve("Invoices ({period})", null, null));
        assertEquals("Invoices", ReportTitle.resolve("Invoices – {period}", null, null));
        assertEquals("Report", ReportTitle.resolve("{period}", null, null));
    }
}
