package com.sheetreport.ingestion;

import com.sheetreport.common.DataTable;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

@Service
public class IngestionService {

    private static final int MAX_ROWS = 10000;
    private static final int MAX_COLUMNS = 100;

    public DataTable parseFile(MultipartFile file) throws IOException {
        String filename = file.getOriginalFilename();
        if (filename == null) throw new IllegalArgumentException("Invalid file");

        if (filename.endsWith(".csv")) {
            return parseCsv(file);
        } else if (filename.endsWith(".xlsx") || filename.endsWith(".xls")) {
            return parseExcel(file);
        } else {
            throw new IllegalArgumentException("Unsupported file format");
        }
    }

    private DataTable parseCsv(MultipartFile file) throws IOException {
        try (Reader reader = new InputStreamReader(file.getInputStream());
             CSVParser csvParser = new CSVParser(reader, CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).build())) {

            List<String> headers = new ArrayList<>(csvParser.getHeaderNames());
            if (headers.size() > MAX_COLUMNS) throw new IllegalArgumentException("Too many columns");

            List<Map<String, Object>> rows = new ArrayList<>();
            for (CSVRecord record : csvParser) {
                if (rows.size() >= MAX_ROWS) break;
                Map<String, Object> rowMap = new HashMap<>();
                for (String header : headers) {
                    rowMap.put(header, record.get(header));
                }
                rows.add(rowMap);
            }
            return DataTable.builder().headers(headers).rows(rows).build();
        }
    }

    private DataTable parseExcel(MultipartFile file) throws IOException {
        try (Workbook workbook = WorkbookFactory.create(file.getInputStream())) {
            Sheet sheet = workbook.getSheetAt(0);
            Iterator<Row> rowIterator = sheet.iterator();

            if (!rowIterator.hasNext()) return DataTable.builder().headers(Collections.emptyList()).rows(Collections.emptyList()).build();

            Row headerRow = rowIterator.next();
            List<String> headers = StreamSupport.stream(headerRow.spliterator(), false)
                    .map(cell -> cell.getStringCellValue())
                    .collect(Collectors.toList());

            if (headers.size() > MAX_COLUMNS) throw new IllegalArgumentException("Too many columns");

            List<Map<String, Object>> rows = new ArrayList<>();
            int rowCount = 0;
            while (rowIterator.hasNext() && rowCount < MAX_ROWS) {
                Row row = rowIterator.next();
                Map<String, Object> rowMap = new HashMap<>();
                for (int i = 0; i < headers.size(); i++) {
                    Cell cell = row.getCell(i);
                    rowMap.put(headers.get(i), getCellValue(cell));
                }
                rows.add(rowMap);
                rowCount++;
            }
            return DataTable.builder().headers(headers).rows(rows).build();
        }
    }

    private Object getCellValue(Cell cell) {
        if (cell == null) return null;
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> cell.getNumericCellValue();
            case BOOLEAN -> cell.getBooleanCellValue();
            default -> null;
        };
    }
}
