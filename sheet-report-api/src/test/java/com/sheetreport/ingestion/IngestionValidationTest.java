package com.sheetreport.ingestion;

import com.sheetreport.common.DataTable;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class IngestionValidationTest {

    private final IngestionService svc = new IngestionService(5, 4);

    private MockMultipartFile csv(String name, byte[] bytes) { return new MockMultipartFile("file", name, "text/csv", bytes); }
    private MockMultipartFile csv(String text) { return csv("t.csv", text.getBytes(StandardCharsets.UTF_8)); }
    private String error(MockMultipartFile f) { return assertThrows(InvalidUploadException.class, () -> svc.parseFile(f)).getMessage(); }

    private MockMultipartFile xlsx(Workbook wb) throws Exception {
        try (wb; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            wb.write(out);
            return new MockMultipartFile("file", "t.xlsx", "application/octet-stream", out.toByteArray());
        }
    }

    // ---- limits & rejection --------------------------------------------------------------------------

    @Test void tooManyRowsIsRejectedNotTruncated() {
        assertTrue(error(csv("a\n1\n2\n3\n4\n5\n6")).contains("more than 5 data rows"));
    }

    @Test void exactlyTheRowLimitIsAccepted() throws Exception {
        assertEquals(5, svc.parseFile(csv("a\n1\n2\n3\n4\n5")).getRows().size());
    }

    @Test void tooManyColumnsIsRejected() {
        assertTrue(error(csv("a,b,c,d,e\n1,2,3,4,5")).contains("5 columns"));
    }

    @Test void emptyAndHeaderOnlyFilesGiveClearErrors() {
        assertEquals("The file is empty.", error(csv("empty.csv", new byte[0])));
        assertEquals("The file has a header row but no data rows.", error(csv("a,b\n")));
    }

    @Test void unsupportedAndMisnamedFilesAreRejected() {
        assertTrue(error(csv("t.txt", "a".getBytes())).contains("Unsupported file type"));
        assertTrue(error(csv("t.xlsm", "a".getBytes())).contains("Macro-enabled"));
        assertTrue(error(new MockMultipartFile("file", "t.xlsx", "x", "not a zip".getBytes())).contains("does not look like"));
        assertTrue(error(csv("t.csv", new byte[]{'a', 0, 'b'})).contains("binary"));
    }

    @Test void macroEnabledContentInsideXlsxIsRejected() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            z.putNextEntry(new ZipEntry("xl/vbaProject.bin"));
            z.write(1);
            z.closeEntry();
        }
        assertTrue(error(new MockMultipartFile("file", "t.xlsx", "x", out.toByteArray())).contains("macros"));
    }

    // ---- CSV correctness -----------------------------------------------------------------------------

    @Test void upperCaseExtensionAndBomAreHandled() throws Exception {
        byte[] body = "﻿Month,Revenue\nJan,10".getBytes(StandardCharsets.UTF_8);
        DataTable t = svc.parseFile(csv("DATA.CSV", body));
        assertEquals("Month", t.getHeaders().get(0)); // a BOM would make this "﻿Month"
        assertEquals("Jan", t.getRows().get(0).get("Month"));
    }

    @Test void semicolonAndTabDelimitersAreDetected() throws Exception {
        assertEquals(2, svc.parseFile(csv("a;b\n1;2")).getHeaders().size());
        assertEquals(2, svc.parseFile(csv("a\tb\n1\t2")).getHeaders().size());
        assertEquals("x,y", svc.parseFile(csv("a;b\n\"x,y\";2")).getRows().get(0).get("a")); // comma inside quotes
    }

    @Test void legacyEncodingIsDecodedWithAWarning() throws Exception {
        DataTable t = svc.parseFile(csv("t.csv", "Name\nJosé".getBytes(Charset.forName("windows-1252"))));
        assertEquals("José", t.getRows().get(0).get("Name"));
        assertTrue(t.getWarnings().stream().anyMatch(w -> w.contains("Windows-1252")));
    }

    @Test void blankDuplicateAndEmptyColumnsAreHandledVisibly() throws Exception {
        DataTable t = svc.parseFile(csv("Sales,Sales,,\n1,2,3,\n4,5,6,"));
        assertEquals(java.util.List.of("Sales", "Sales (2)", "Column 3"), t.getHeaders()); // trailing empty column dropped
        assertTrue(t.getWarnings().stream().anyMatch(w -> w.contains("renamed")));
        assertTrue(t.getWarnings().stream().anyMatch(w -> w.contains("no header")));
    }

    @Test void blankRowsAreSkippedAndShortRowsPadded() throws Exception {
        DataTable t = svc.parseFile(csv("a,b\n1,2\n,\n3"));
        assertEquals(2, t.getRows().size());
        assertNull(t.getRows().get(1).get("b"));
    }

    // ---- Excel correctness ---------------------------------------------------------------------------

    @Test void numericHeadersDatesFormulasAndErrorsAreReadCorrectly() throws Exception {
        Workbook wb = new XSSFWorkbook();
        Sheet s = wb.createSheet("Data");
        Row h = s.createRow(0);
        h.createCell(0).setCellValue(2023);          // numeric header used to crash the parser
        h.createCell(1).setCellValue("When");
        h.createCell(2).setCellValue("Calc");
        Row r = s.createRow(1);
        r.createCell(0).setCellValue(80000);
        Cell d = r.createCell(1);
        d.setCellValue(java.time.LocalDate.of(2024, 3, 5));
        CellStyle style = wb.createCellStyle();
        style.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("yyyy-mm-dd"));
        d.setCellStyle(style);
        r.createCell(2).setCellFormula("A2+1");
        Row bad = s.createRow(2);
        bad.createCell(0).setCellFormula("1/0");
        wb.createSheet("Other");
        wb.getCreationHelper().createFormulaEvaluator().evaluateAll();

        DataTable t = svc.parseFile(xlsx(wb));
        assertEquals("2023", t.getHeaders().get(0));
        assertEquals(80000L, t.getRows().get(0).get("2023"));
        assertEquals("2024-03-05", t.getRows().get(0).get("When"));
        assertEquals(80001L, t.getRows().get(0).get("Calc"));
        assertEquals(1, t.getRows().size()); // the row holding only an error cell is blank once the error is dropped
        assertTrue(t.getWarnings().stream().anyMatch(w -> w.contains("Excel errors")));
        assertTrue(t.getWarnings().stream().anyMatch(w -> w.contains("Only the first sheet")));
        assertTrue(t.getWarnings().stream().anyMatch(w -> w.contains("formula cell")));
    }

    @Test void blankHeaderCellDoesNotShiftLaterColumns() throws Exception {
        Workbook wb = new XSSFWorkbook();
        Sheet s = wb.createSheet("S");
        Row h = s.createRow(0);
        h.createCell(0).setCellValue("A");
        h.createCell(2).setCellValue("C");           // column B has no header
        Row r = s.createRow(1);
        r.createCell(0).setCellValue("a1");
        r.createCell(1).setCellValue("b1");
        r.createCell(2).setCellValue("c1");
        DataTable t = svc.parseFile(xlsx(wb));
        assertEquals("c1", t.getRows().get(0).get("C"));
        assertEquals("b1", t.getRows().get(0).get("Column 2"));
    }

    @Test void excelRowLimitIsEnforced() throws Exception {
        Workbook wb = new XSSFWorkbook();
        Sheet s = wb.createSheet("S");
        s.createRow(0).createCell(0).setCellValue("A");
        for (int i = 1; i <= 6; i++) s.createRow(i).createCell(0).setCellValue(i);
        assertTrue(error(xlsx(wb)).contains("more than 5 data rows"));
    }
}
