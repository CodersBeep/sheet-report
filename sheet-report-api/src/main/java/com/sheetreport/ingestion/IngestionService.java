package com.sheetreport.ingestion;

import com.sheetreport.common.DataTable;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Reads CSV/Excel uploads into a DataTable. Anything that could silently change the numbers (truncation, shifted
 * columns, unreadable formulas) is either rejected with a clear message or reported as a warning.
 */
@Service
public class IngestionService {

    private final int maxRows;
    private final int maxColumns;

    public IngestionService() { this(10_000, 100); }

    @Autowired
    public IngestionService(@Value("${app.upload.max-rows:10000}") int maxRows,
                            @Value("${app.upload.max-columns:100}") int maxColumns) {
        this.maxRows = maxRows;
        this.maxColumns = maxColumns;
        ZipSecureFile.setMaxEntrySize(200L * 1024 * 1024); // bound decompression of .xlsx parts (zip-bomb guard)
    }

    /** Positional, not-yet-validated sheet contents. */
    private record Raw(List<String> headers, List<List<Object>> rows, List<String> warnings) { }

    public DataTable parseFile(MultipartFile file) throws IOException {
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        byte[] data = file.getBytes();
        if (data.length == 0) throw new InvalidUploadException("The file is empty.");

        Raw raw;
        if (name.endsWith(".csv")) {
            raw = parseCsv(data);
        } else if (name.endsWith(".xlsx")) {
            requireSignature(data, new int[]{0x50, 0x4B, 0x03, 0x04}, "an .xlsx workbook");
            rejectMacros(data);
            raw = parseExcel(data);
        } else if (name.endsWith(".xls")) {
            requireSignature(data, new int[]{0xD0, 0xCF, 0x11, 0xE0}, "an .xls workbook");
            raw = parseExcel(data);
        } else if (name.endsWith(".pdf")) {
            requireSignature(data, new int[]{0x25, 0x50, 0x44, 0x46}, "a PDF");
            raw = parsePdf(data);
        } else if (name.endsWith(".xlsm") || name.endsWith(".xlsb")) {
            throw new InvalidUploadException("Macro-enabled and binary workbooks are not supported. Save the file as .xlsx or .csv and upload that.");
        } else {
            throw new InvalidUploadException("Unsupported file type. Upload a .csv, .xlsx, .xls or .pdf file.");
        }
        return finish(raw);
    }

    /** The main table of a text-based PDF; what was cleaned up is reported as warnings for the user to check. */
    private Raw parsePdf(byte[] data) {
        PdfTableReader.Result r;
        try {
            r = PdfTableReader.read(new java.io.ByteArrayInputStream(data));
        } catch (IOException e) {
            throw new InvalidUploadException("This PDF could not be read. It may be damaged; try exporting it again.");
        }
        List<List<Object>> rows = new ArrayList<>();
        for (var row : r.rows()) rows.add(new ArrayList<>(row.values()));
        List<String> warnings = new ArrayList<>();
        warnings.add("Read " + r.rows().size() + " rows from a " + r.pages() + "-page PDF. Check a few against the PDF before building the report.");
        warnings.addAll(r.notes());
        return new Raw(new ArrayList<>(r.header()), rows, warnings);
    }

    // ---- shared validation ------------------------------------------------------------------------------

    private DataTable finish(Raw raw) {
        List<String> warnings = raw.warnings();
        int width = raw.headers().size();
        if (width == 0) throw new InvalidUploadException("No header row was found. The first row must contain column names.");

        // Drop trailing/unnamed columns that hold no data (common leftovers from spreadsheet formatting).
        boolean[] keep = new boolean[width];
        for (int c = 0; c < width; c++) {
            boolean named = !raw.headers().get(c).isBlank();
            boolean hasData = false;
            for (List<Object> row : raw.rows()) if (c < row.size() && !isBlank(row.get(c))) { hasData = true; break; }
            keep[c] = named || hasData;
        }
        List<String> headers = new ArrayList<>();
        List<Integer> index = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (int c = 0; c < width; c++) {
            if (!keep[c]) continue;
            String h = raw.headers().get(c).trim();
            if (h.isEmpty()) { h = "Column " + (c + 1); warnings.add("Column " + (c + 1) + " had no header and was named \"" + h + "\"."); }
            String unique = h;
            for (int n = 2; !used.add(unique.toLowerCase(Locale.ROOT)); n++) unique = h + " (" + n + ")";
            if (!unique.equals(h)) warnings.add("Duplicate column name \"" + h + "\" was renamed \"" + unique + "\".");
            headers.add(unique);
            index.add(c);
        }
        if (headers.isEmpty()) throw new InvalidUploadException("No columns with data were found.");
        if (headers.size() > maxColumns) {
            throw new InvalidUploadException("The file has " + headers.size() + " columns; the limit is " + maxColumns + ".");
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        for (List<Object> r : raw.rows()) {
            if (r.stream().allMatch(IngestionService::isBlank)) continue; // skip fully blank rows
            if (rows.size() >= maxRows) {
                throw new InvalidUploadException("The file has more than " + maxRows + " data rows. Split it or remove unneeded rows; the limit is " + maxRows + ".");
            }
            Map<String, Object> m = new LinkedHashMap<>();
            for (int i = 0; i < headers.size(); i++) {
                int c = index.get(i);
                Object v = c < r.size() ? r.get(c) : null;
                m.put(headers.get(i), isBlank(v) ? null : v);
            }
            rows.add(m);
        }
        if (rows.isEmpty()) throw new InvalidUploadException("The file has a header row but no data rows.");
        return DataTable.builder().headers(headers).rows(rows).warnings(warnings).build();
    }

    private static boolean isBlank(Object v) { return v == null || v.toString().isBlank(); }

    private static void requireSignature(byte[] data, int[] sig, String what) {
        for (int i = 0; i < sig.length; i++) {
            if (data.length <= i || (data[i] & 0xFF) != sig[i]) {
                throw new InvalidUploadException("This file does not look like " + what + ". It may be corrupt or have the wrong extension.");
            }
        }
    }

    private void rejectMacros(byte[] data) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry e;
            int entries = 0;
            while ((e = zip.getNextEntry()) != null) {
                if (++entries > 5000) throw new InvalidUploadException("The workbook contains too many internal parts.");
                if (e.getName().toLowerCase(Locale.ROOT).contains("vbaproject")) {
                    throw new InvalidUploadException("This workbook contains macros, which are not supported. Save a copy without macros as .xlsx and upload that.");
                }
            }
        } catch (IOException e) {
            throw new InvalidUploadException("The workbook could not be read. It may be corrupt.");
        }
    }

    // ---- CSV --------------------------------------------------------------------------------------------

    private Raw parseCsv(byte[] data) throws IOException {
        List<String> warnings = new ArrayList<>();
        for (byte b : data) if (b == 0) throw new InvalidUploadException("This does not look like a text CSV file (it contains binary data).");

        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString();
        } catch (CharacterCodingException e) {
            text = new String(data, Charset.forName("windows-1252"));
            warnings.add("The file is not UTF-8; it was read as Windows-1252. Check that accented characters look right.");
        }
        if (text.startsWith("﻿")) text = text.substring(1); // Excel's BOM would otherwise corrupt the first column name

        char delimiter = detectDelimiter(text);
        List<String> headers = null;
        List<List<Object>> rows = new ArrayList<>();
        int wide = 0;
        try (CSVParser parser = CSVFormat.DEFAULT.builder().setDelimiter(delimiter).setIgnoreEmptyLines(true).build()
                .parse(new StringReader(text))) {
            for (CSVRecord rec : parser) {
                if (headers == null) {
                    headers = new ArrayList<>();
                    rec.forEach(headers::add);
                    continue;
                }
                if (rows.size() > maxRows + 1_000) { // fail fast on huge files; exact count is enforced in finish()
                    throw new InvalidUploadException("The file has more than " + maxRows + " data rows; the limit is " + maxRows + ".");
                }
                if (headers != null && rec.size() > headers.size()) wide++;
                List<Object> row = new ArrayList<>(rec.size());
                rec.forEach(row::add);
                rows.add(row);
            }
        } catch (InvalidUploadException e) {
            throw e;
        } catch (RuntimeException | IOException e) {
            throw new InvalidUploadException("The CSV could not be read. Check for unbalanced quotes or a damaged file.");
        }
        if (headers == null) throw new InvalidUploadException("The file is empty.");
        if (wide > 0) warnings.add(wide + " row(s) had more values than there are headers; the extra values were ignored.");
        return new Raw(headers, rows, warnings);
    }

    /** Picks the most frequent of , ; tab | on the first non-empty line (outside quotes). */
    private static char detectDelimiter(String text) {
        String line = text.lines().filter(l -> !l.isBlank()).findFirst().orElse("");
        char[] candidates = {',', ';', '\t', '|'};
        int[] counts = new int[candidates.length];
        boolean quoted = false;
        for (char ch : line.toCharArray()) {
            if (ch == '"') quoted = !quoted;
            else if (!quoted) for (int i = 0; i < candidates.length; i++) if (ch == candidates[i]) counts[i]++;
        }
        int best = 0;
        for (int i = 1; i < counts.length; i++) if (counts[i] > counts[best]) best = i;
        return counts[best] == 0 ? ',' : candidates[best];
    }

    // ---- Excel ------------------------------------------------------------------------------------------

    private Raw parseExcel(byte[] data) throws IOException {
        List<String> warnings = new ArrayList<>();
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(data))) {
            if (wb.getNumberOfSheets() == 0) throw new InvalidUploadException("The workbook has no sheets.");
            Sheet sheet = wb.getSheetAt(0);
            if (wb.getNumberOfSheets() > 1) {
                warnings.add("Only the first sheet (\"" + sheet.getSheetName() + "\") was read; the workbook has " + wb.getNumberOfSheets() + " sheets.");
            }
            DataFormatter fmt = new DataFormatter();
            FormulaStats stats = new FormulaStats();

            Row headerRow = null;
            int first = sheet.getFirstRowNum();
            for (int r = first; r <= Math.min(sheet.getLastRowNum(), first + 50) && headerRow == null; r++) {
                Row row = sheet.getRow(r);
                if (row != null && row.getLastCellNum() > 0 && rowHasContent(row, fmt)) headerRow = row;
            }
            if (headerRow == null) throw new InvalidUploadException("The first sheet is empty.");

            int width = Math.max(headerRow.getLastCellNum(), 0);
            List<String> headers = new ArrayList<>();
            for (int c = 0; c < width; c++) {
                Cell cell = headerRow.getCell(c);
                headers.add(cell == null ? "" : fmt.formatCellValue(cell).trim());
            }

            List<List<Object>> rows = new ArrayList<>();
            for (int r = headerRow.getRowNum() + 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                if (rows.size() > maxRows + 1_000) {
                    throw new InvalidUploadException("The file has more than " + maxRows + " data rows; the limit is " + maxRows + ".");
                }
                List<Object> values = new ArrayList<>(width);
                for (int c = 0; c < width; c++) values.add(cellValue(row.getCell(c), stats));
                rows.add(values);
            }
            if (stats.formulas > 0) warnings.add(stats.formulas + " formula cell(s) were read using the values saved in the file; they are not recalculated.");
            if (stats.errors > 0) warnings.add(stats.errors + " cell(s) contain Excel errors (such as #DIV/0!) and were treated as empty.");
            return new Raw(headers, rows, warnings);
        } catch (EncryptedDocumentException e) {
            throw new InvalidUploadException("This workbook is password-protected. Remove the password and upload it again.");
        } catch (InvalidUploadException e) {
            throw e;
        } catch (RuntimeException | IOException e) {
            throw new InvalidUploadException("The workbook could not be read. It may be corrupt or in an unsupported format.");
        }
    }

    private static boolean rowHasContent(Row row, DataFormatter fmt) {
        for (Cell c : row) if (!fmt.formatCellValue(c).isBlank()) return true;
        return false;
    }

    private static final class FormulaStats { int formulas; int errors; }

    private Object cellValue(Cell cell, FormulaStats stats) {
        if (cell == null) return null;
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) { stats.formulas++; type = cell.getCachedFormulaResultType(); }
        return switch (type) {
            case STRING -> {
                String s = cell.getStringCellValue();
                yield s.isBlank() ? null : s;
            }
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    var dt = cell.getLocalDateTimeCellValue();
                    yield dt == null ? null : (dt.toLocalTime().equals(java.time.LocalTime.MIDNIGHT) ? dt.toLocalDate().toString() : dt.toString());
                }
                double d = cell.getNumericCellValue();
                yield (d == Math.rint(d) && Math.abs(d) < 1e15) ? (Object) (long) d : (Object) d;
            }
            case BOOLEAN -> cell.getBooleanCellValue();
            case ERROR -> { stats.errors++; yield null; }
            default -> null;
        };
    }
}
