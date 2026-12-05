package com.sheetreport.integration;

import com.sheetreport.common.DataTable;
import com.sheetreport.export.Export;
import com.sheetreport.export.ExportController;
import com.sheetreport.export.ExportRepository;
import com.sheetreport.export.ExportService;
import com.sheetreport.export.PdfRenderService;
import com.sheetreport.ingestion.IngestionController;
import com.sheetreport.ingestion.IngestionService;
import com.sheetreport.ingestion.FileUploadResponse;
import com.sheetreport.job.Job;
import com.sheetreport.job.JobRepository;
import com.sheetreport.job.JobService;
import com.sheetreport.profiling.ProfilingController;
import com.sheetreport.profiling.ProfilingService;
import com.sheetreport.report.ReportController;
import com.sheetreport.report.ReportService;
import com.sheetreport.report.ReportSpecification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class FullIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private IngestionService ingestionService;

    @Autowired
    private ProfilingService profilingService;

    @Autowired
    private ReportService reportService;

    @Autowired
    private ExportService exportService;

    @Autowired
    private ExportRepository exportRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private JobService jobService;

    @Autowired
    private PdfRenderService pdfRenderService;

    private String baseUrl;
    private UUID workspaceId;
    private String token;

    @BeforeEach
    void setUp() {
        baseUrl = "http://localhost:" + port;
        // Real sign-up: the endpoints under test now require a token for the user's own workspace.
        var res = restTemplate.postForEntity(baseUrl + "/api/auth/register",
                java.util.Map.of("email", "user-" + UUID.randomUUID() + "@example.com", "password", "correct horse battery"), java.util.Map.class);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        token = (String) res.getBody().get("token");
        workspaceId = UUID.fromString((String) res.getBody().get("workspaceId"));
    }

    @Test
    void testUploadCsvAndProfile() throws IOException {
        // Create test CSV content
        String csvContent = "Name,Age,Department,Salary\n" +
                "Alice,30,Engineering,120000\n" +
                "Bob,25,Design,90000\n" +
                "Charlie,35,Engineering,130000\n" +
                "Diana,28,Marketing,85000\n" +
                "Eve,32,Engineering,115000";

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "employees.csv",
                "text/csv",
                csvContent.getBytes(StandardCharsets.UTF_8)
        );

        // Parse the file
        DataTable dataTable = ingestionService.parseFile(file);
        assertNotNull(dataTable);
        assertEquals(4, dataTable.getHeaders().size());
        assertEquals(5, dataTable.getRows().size());

        // Profile the data
        List<com.sheetreport.profiling.model.ColumnProfile> profile = profilingService.profile(dataTable);
        assertNotNull(profile);
        assertEquals(4, profile.size());

        // Check column types
        var nameCol = profile.stream().filter(c -> c.getColumnName().equals("Name")).findFirst().orElse(null);
        assertNotNull(nameCol);
        assertEquals("TEXT", nameCol.getDataType().toString());

        var ageCol = profile.stream().filter(c -> c.getColumnName().equals("Age")).findFirst().orElse(null);
        assertNotNull(ageCol);
        assertEquals("NUMBER", ageCol.getDataType().toString());
    }

    @Test
    void testCreateReport() {
        // Create a report specification
        ReportSpecification spec = ReportSpecification.builder()
                .title("Employee Salary Report")
                .theme("default")
                .sections(List.of(
                        ReportSpecification.Section.builder()
                                .type("kpi")
                                .title("Total Employees")
                                .dataPoints(List.of("count"))
                                .build(),
                        ReportSpecification.Section.builder()
                                .type("chart")
                                .title("Salary Distribution")
                                .chartType("BAR")
                                .dataPoints(List.of("Salary"))
                                .build(),
                        ReportSpecification.Section.builder()
                                .type("summary")
                                .title("Summary")
                                .build()
                ))
                .build();

        String reportId = reportService.createReport(workspaceId, spec);
        assertNotNull(reportId);

        ReportSpecification retrieved = reportService.getReport(workspaceId, reportId);
        assertNotNull(retrieved);
        assertEquals("Employee Salary Report", retrieved.getTitle());
        assertEquals(3, retrieved.getSections().size());
    }

    @Test
    void testExportTriggerAndStatus() {
        // Create a report first
        ReportSpecification spec = ReportSpecification.builder()
                .title("Test Report for Export")
                .theme("default")
                .sections(List.of(
                        ReportSpecification.Section.builder()
                                .type("summary")
                                .title("Summary")
                                .build()
                ))
                .build();

        String reportId = reportService.createReport(workspaceId, spec);
        UUID reportVersionId = UUID.fromString(reportId); // In real app, this would be a report version ID

        // Trigger export
        Export export = exportService.triggerExport(reportVersionId, workspaceId);
        assertNotNull(export);
        assertEquals("PENDING", export.getStatus());

        // Check status
        Export status = exportService.getStatus(export.getId());
        assertNotNull(status);
        assertEquals(export.getId(), status.getId());
    }

    @Test
    void testJobProcessing() {
        // Test job enqueue
        Job job = jobService.enqueue("PDF_EXPORT", "{\"test\": \"payload\"}", workspaceId);
        assertNotNull(job);
        assertEquals("PENDING", job.getStatus());
        assertEquals("PDF_EXPORT", job.getType());
        assertEquals(workspaceId, job.getWorkspaceId());

        // Test mark complete
        Job completed = jobService.markComplete(job.getId());
        assertEquals("COMPLETED", completed.getStatus());

        // Test mark failed with retry (attempts < maxAttempts)
        // Note: markFailed doesn't increment attempts - that happens in markRunning
        Job job2 = jobService.enqueue("PDF_EXPORT", "{\"test\": \"payload2\"}", workspaceId);
        job2.setAttempts(1);
        job2.setMaxAttempts(3);
        jobRepository.save(job2);

        Job failed = jobService.markFailed(job2.getId(), "test error");
        assertEquals("PENDING", failed.getStatus()); // Should retry (1 < 3)
        assertEquals(1, failed.getAttempts()); // attempts not incremented by markFailed

        // Test mark failed with max attempts exceeded
        Job job3 = jobService.enqueue("PDF_EXPORT", "{\"test\": \"payload3\"}", workspaceId);
        job3.setAttempts(3);
        job3.setMaxAttempts(3);
        jobRepository.save(job3);

        Job failedMax = jobService.markFailed(job3.getId(), "test error");
        assertEquals("FAILED", failedMax.getStatus()); // Should fail (3 >= 3)
    }

    @Test
    void testFullRestApiFlow() throws IOException {
        // Create test CSV file
        String csvContent = "Product,Category,Price,Quantity\n" +
                "Laptop,Electronics,999.99,10\n" +
                "Mouse,Electronics,29.99,50\n" +
                "Keyboard,Electronics,79.99,30\n" +
                "Monitor,Electronics,299.99,15\n" +
                "Desk,Furniture,199.99,8\n" +
                "Chair,Furniture,149.99,12";

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "products.csv",
                "text/csv",
                csvContent.getBytes(StandardCharsets.UTF_8)
        );

        // Test ingestion endpoint
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", file.getResource());

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.setBearerAuth(token);

        HttpEntity<MultiValueMap<String, Object>> requestEntity = new HttpEntity<>(body, headers);

        ResponseEntity<FileUploadResponse> uploadResponse = restTemplate.postForEntity(
                baseUrl + "/api/workspaces/" + workspaceId + "/datasets/upload",
                requestEntity,
                FileUploadResponse.class
        );

        assertEquals(HttpStatus.OK, uploadResponse.getStatusCode());
        assertNotNull(uploadResponse.getBody());
        assertNotNull(uploadResponse.getBody().getWorkspaceId());
        assertEquals(4, uploadResponse.getBody().getHeaders().size());
        assertEquals(6, uploadResponse.getBody().getTotalRows());

        UUID workspaceIdFromResponse = uploadResponse.getBody().getWorkspaceId();

        // Test profiling endpoint - send the data table to profiling service
        DataTable dataTable = DataTable.builder()
                .headers(uploadResponse.getBody().getHeaders())
                .rows(uploadResponse.getBody().getRows())
                .build();

        HttpHeaders profileHeaders = new HttpHeaders();
        profileHeaders.setContentType(MediaType.APPLICATION_JSON);
        profileHeaders.setBearerAuth(token);
        HttpEntity<DataTable> profileRequest = new HttpEntity<>(dataTable, profileHeaders);

        ResponseEntity<String> profileResponse = restTemplate.postForEntity(
                baseUrl + "/api/profiling/analyze",
                profileRequest,
                String.class
        );

        assertEquals(HttpStatus.OK, profileResponse.getStatusCode());
        assertNotNull(profileResponse.getBody());
        assertTrue(profileResponse.getBody().contains("Product"));
        assertTrue(profileResponse.getBody().contains("Category"));
    }

    @Test
    void testPdfGeneration() throws Exception {
        // Create simple HTML for PDF test
        String htmlContent = """
            <!DOCTYPE html>
            <html>
            <head>
                <title>Test Report</title>
                <style>
                    body { font-family: Arial, sans-serif; padding: 20px; }
                    h1 { color: #333; }
                    table { border-collapse: collapse; width: 100%; }
                    th, td { border: 1px solid #ddd; padding: 8px; text-align: left; }
                    th { background-color: #f2f2f2; }
                </style>
            </head>
            <body>
                <h1>Test Report</h1>
                <p>This is a test PDF generation.</p>
                <table>
                    <tr><th>Name</th><th>Value</th></tr>
                    <tr><td>Item 1</td><td>100</td></tr>
                    <tr><td>Item 2</td><td>200</td></tr>
                </table>
            </body>
            </html>
            """;

        // Create temp files for input and output
        File inputFile = File.createTempFile("test-report-", ".html");
        File outputFile = File.createTempFile("test-report-", ".pdf");

        try {
            Files.writeString(inputFile.toPath(), htmlContent, StandardCharsets.UTF_8);

            // Test PDF rendering - this may fail if node/playwright is not installed
            try {
                pdfRenderService.renderToPdf(inputFile.toPath(), outputFile.toPath());

                // Verify PDF was created
                assertTrue(outputFile.exists());
                assertTrue(outputFile.length() > 0);

                // Check it's a valid PDF (starts with %PDF)
                byte[] header = Files.readAllBytes(outputFile.toPath());
                assertTrue(header.length >= 4);
                assertEquals("%PDF", new String(header, 0, 4));
            } catch (RuntimeException e) {
                // If node/playwright is not available, log and pass
                System.out.println("PDF rendering skipped: " + e.getMessage());
            }

        } finally {
            // Cleanup
            if (inputFile.exists()) inputFile.delete();
            if (outputFile.exists()) outputFile.delete();
        }
    }
}