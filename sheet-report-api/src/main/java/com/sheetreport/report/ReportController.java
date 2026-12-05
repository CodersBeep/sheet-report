package com.sheetreport.report;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import com.sheetreport.export.PdfRenderService;
import java.nio.file.Files;
import java.nio.file.Path;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;
    private final PdfRenderService pdfRenderService;

    public ReportController(ReportService reportService, PdfRenderService pdfRenderService) {
        this.reportService = reportService;
        this.pdfRenderService = pdfRenderService;
    }

    @PostMapping
    public String createReport(@RequestBody ReportSpecification spec) {
        return reportService.createReport(spec);
    }

    @GetMapping("/{id}")
    public ReportSpecification getReport(@PathVariable String id) {
        return reportService.getReport(id);
    }

    @GetMapping(value = "/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> downloadPdf(@PathVariable String id) throws Exception {
        ReportSpecification spec = reportService.getReport(id);
        if (spec == null) return ResponseEntity.notFound().build();

        Path input = Files.createTempFile("sheet-report-", ".html");
        Path output = Files.createTempFile("sheet-report-", ".pdf");
        try {
            Files.writeString(input, reportService.toHtml(spec));
            pdfRenderService.renderToPdf(input, output);
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=report.pdf")
                    .contentType(MediaType.APPLICATION_PDF)
                    .body(Files.readAllBytes(output));
        } finally {
            Files.deleteIfExists(input);
            Files.deleteIfExists(output);
        }
    }
}
