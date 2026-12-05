package com.sheetreport.ingestion;

import com.sheetreport.common.DataTable;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

public class IngestionServiceTest {

    private final IngestionService ingestionService = new IngestionService();

    @Test
    public void testCsvParsing() throws IOException {
        String csvContent = "Name,Age,Role\nAlice,30,Engineer\nBob,25,Designer";
        MockMultipartFile file = new MockMultipartFile("file", "test.csv", "text/csv", csvContent.getBytes(StandardCharsets.UTF_8));

        DataTable data = ingestionService.parseFile(file);

        assertEquals(3, data.getHeaders().size());
        assertEquals(2, data.getRows().size());
        assertEquals("Alice", data.getRows().get(0).get("Name"));
    }

    @Test
    public void testExcelParsing() throws IOException {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Sheet1");
            Row headerRow = sheet.createRow(0);
            headerRow.createCell(0).setCellValue("Product");
            headerRow.createCell(1).setCellValue("Price");

            Row row1 = sheet.createRow(1);
            row1.createCell(0).setCellValue("Laptop");
            row1.createCell(1).setCellValue(1200.50);

            workbook.write(out);

            MockMultipartFile file = new MockMultipartFile(
                    "file",
                    "test.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    out.toByteArray()
            );

            DataTable data = ingestionService.parseFile(file);

            assertEquals(2, data.getHeaders().size());
            assertEquals("Product", data.getHeaders().get(0));
            assertEquals("Price", data.getHeaders().get(1));
            assertEquals(1, data.getRows().size());
            assertEquals("Laptop", data.getRows().get(0).get("Product"));
            assertEquals(1200.50, data.getRows().get(0).get("Price"));
        }
    }
}
