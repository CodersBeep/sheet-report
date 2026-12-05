package com.sheetreport.ingestion;

import org.apache.commons.csv.CSVFormat;
import org.junit.jupiter.api.Test;

import java.io.FileInputStream;
import java.io.FileReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Reads the generated PDFs in test-data/pdf and compares every cell with the truth CSV beside each one. */
class PdfTableReaderTest {

    private static final Path DIR = Path.of("..", "test-data", "pdf");

    private record Score(int rowsRead, int rowsTrue, int cellsRight, int cells, List<String> misses) {
        double accuracy() { return cells == 0 ? 0 : 100.0 * cellsRight / cells; }
    }

    private static Score score(String name) throws Exception {
        PdfTableReader.Result r;
        try (var in = new FileInputStream(DIR.resolve(name + ".pdf").toFile())) { r = PdfTableReader.read(in); }
        var truth = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).build()
                .parse(new FileReader(DIR.resolve(name + ".truth.csv").toFile())).getRecords();
        List<String> cols = truth.isEmpty() ? List.of() : new ArrayList<>(truth.get(0).toMap().keySet());
        int right = 0, cells = 0;
        List<String> misses = new ArrayList<>();
        for (int i = 0; i < truth.size(); i++) {
            Map<String, String> want = truth.get(i).toMap();
            Map<String, Object> got = i < r.rows().size() ? r.rows().get(i) : Map.of();
            List<Object> gotValues = new ArrayList<>(got.values());
            for (int c = 0; c < cols.size(); c++) {
                cells++;
                String w = PdfTableReader.normalizeNumber(want.get(cols.get(c)));
                String g = c < gotValues.size() ? String.valueOf(gotValues.get(c)) : "";
                if (w.equals(g)) right++;
                else if (misses.size() < 5) misses.add("row " + (i + 1) + " " + cols.get(c) + ": want [" + w + "] got [" + g + "]");
            }
        }
        System.out.printf("%-20s header=%s rows %d/%d cells %.1f%% notes=%s%n  %s%n", name, r.header(), r.rows().size(), truth.size(),
                100.0 * right / Math.max(1, cells), r.notes(), misses);
        return new Score(r.rows().size(), truth.size(), right, cells, misses);
    }

    @Test void readsARuledInvoiceExport() throws Exception {
        Score s = score("invoice-export");
        assertEquals(s.rowsTrue(), s.rowsRead());
        assertEquals(100.0, s.accuracy(), 0.001, s.misses().toString());
    }

    @Test void readsABankStatementWithoutGridLines() throws Exception {
        Score s = score("bank-statement");
        assertEquals(s.rowsTrue(), s.rowsRead());
        assertEquals(100.0, s.accuracy(), 0.001, s.misses().toString());
    }

    @Test void joinsWrappedLinesAndChecksTheTotal() throws Exception {
        Score s = score("statement-wrapped");
        PdfTableReader.Result r;
        try (var in = new FileInputStream(DIR.resolve("statement-wrapped.pdf").toFile())) { r = PdfTableReader.read(in); }
        assertEquals(List.of("Date", "Reference", "Description", "Amount"), r.header());
        assertTrue(r.notes().stream().anyMatch(n -> n.contains("Amount total of 195,891.37 matches")), r.notes().toString());
        assertEquals(s.rowsTrue(), s.rowsRead());
        assertEquals(100.0, s.accuracy(), 0.001, s.misses().toString());
    }

    @Test void mendsAHeaderWordCutByAColumnEdge() {
        assertEquals(List.of("Description", "Amount"), PdfTableReader.mendSplitWords(List.of("Description Amo", "unt")));
        assertEquals(List.of("Paid out", "Paid in"), PdfTableReader.mendSplitWords(List.of("Paid out", "Paid in")));
    }

    @Test void rejectsAPdfWithNoText() {
        var e = assertThrows(InvalidUploadException.class, () -> PdfTableReader.clean(List.of(List.of("Hello", "world")), new ArrayList<>(), 1));
        assertTrue(e.getMessage().contains("No table"));
    }
}
