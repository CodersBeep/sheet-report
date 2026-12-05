package com.sheetreport.ingestion;

import org.apache.pdfbox.pdmodel.PDDocument;
import technology.tabula.ObjectExtractor;
import technology.tabula.Page;
import technology.tabula.RectangularTextContainer;
import technology.tabula.Table;
import technology.tabula.detectors.NurminenDetectionAlgorithm;
import technology.tabula.extractors.BasicExtractionAlgorithm;
import technology.tabula.extractors.SpreadsheetExtractionAlgorithm;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Reads the main table out of a text-based PDF (bank statements, accounting exports, supplier statements).
 * Scanned PDFs have no text layer and are rejected with a clear message.
 *
 * <p>Ruled tables (grid lines) are read cell by cell. Tables without lines are read in two passes: the column edges
 * are learned from the pages where a table area is detected, then every page is read in full with those edges, so
 * header rows and pages the detector missed are kept. The rows are then cleaned: the header is found, repeated headers,
 * titles and "Page 1 of 3" footers are dropped, wrapped lines are joined back onto their row, and a "Total" row is
 * removed and checked against the column sum.
 */
public final class PdfTableReader {

    public static final int MAX_PAGES = 50;

    /**
     * @param header column names
     * @param rows one map per data row, column name to text
     * @param notes what was cleaned or checked, in plain words, for the user to review
     * @param pages pages read
     */
    public record Result(List<String> header, List<Map<String, Object>> rows, List<String> notes, int pages) { }

    private static final Pattern NUMBER = Pattern.compile("^[(-]?[$£€₹]?\\s?\\d{1,3}(?:[,]\\d{3})*(?:\\.\\d+)?\\)?$|^[(-]?[$£€₹]?\\d+(?:\\.\\d+)?\\)?$");
    private static final Pattern US_THOUSANDS = Pattern.compile("^-?\\d{1,3}(,\\d{3})+(\\.\\d+)?$");
    private static final Pattern PAGE_FOOTER = Pattern.compile("(?i)\\bpage\\s+\\d+(\\s*(of|/)\\s*\\d+)?\\b");
    private static final Pattern TOTAL = Pattern.compile("(?i)^(grand\\s+)?totals?:?$|^(closing|ending)\\s+balance$");

    private PdfTableReader() { }

    public static Result read(InputStream pdf) throws IOException {
        // Bounded memory: up to 64 MB in RAM, the rest in temporary files.
        try (PDDocument doc = PDDocument.load(pdf, org.apache.pdfbox.io.MemoryUsageSetting.setupMixed(64L * 1024 * 1024))) {
            if (doc.isEncrypted()) throw new InvalidUploadException("This PDF is password-protected. Remove the password and upload it again.");
            int pageCount = doc.getNumberOfPages();
            if (pageCount > MAX_PAGES) throw new InvalidUploadException("This PDF has " + pageCount + " pages. Upload at most " + MAX_PAGES + ".");
            ObjectExtractor extractor = new ObjectExtractor(doc);
            List<Page> pages = new ArrayList<>();
            extractor.extract().forEachRemaining(pages::add);
            if (pages.stream().allMatch(p -> p.getText().isEmpty())) {
                throw new InvalidUploadException("This PDF has no text in it, so it is probably a scan or photo. "
                        + "Export the statement from your bank or accounting software as a PDF, CSV or Excel file instead.");
            }
            List<List<String>> raw = new ArrayList<>();
            List<String> notes = new ArrayList<>();
            boolean ruled = pages.stream().anyMatch(p -> new SpreadsheetExtractionAlgorithm().isTabular(p));
            if (ruled) {
                for (Page p : pages) for (Table t : new SpreadsheetExtractionAlgorithm().extract(p)) raw.addAll(texts(t));
            } else {
                List<Float> edges = columnEdges(pages);
                for (Page p : pages) {
                    List<Table> tables = edges.isEmpty() ? new BasicExtractionAlgorithm().extract(p)
                            : new BasicExtractionAlgorithm().extract(p, edges);
                    for (Table t : tables) raw.addAll(texts(t));
                }
            }
            return clean(raw, notes, pages.size());
        }
    }

    /** Column edges learned from the table areas the detector finds: the midpoint of the gap between neighbouring columns. */
    static List<Float> columnEdges(List<Page> pages) {
        List<Float> best = List.of();
        int bestRows = 0;
        for (Page p : pages) {
            for (var area : new NurminenDetectionAlgorithm().detect(p)) {
                for (Table t : new BasicExtractionAlgorithm().extract(p.getArea(area))) {
                    int cols = t.getColCount();
                    if (cols < 2 || t.getRowCount() <= bestRows) continue;
                    float[] left = new float[cols];
                    float[] right = new float[cols];
                    java.util.Arrays.fill(left, Float.MAX_VALUE);
                    for (List<RectangularTextContainer> row : t.getRows()) {
                        for (int c = 0; c < row.size() && c < cols; c++) {
                            RectangularTextContainer cell = row.get(c);
                            if (cell.getText().isBlank()) continue;
                            left[c] = Math.min(left[c], (float) cell.getLeft());
                            right[c] = Math.max(right[c], (float) cell.getRight());
                        }
                    }
                    List<Float> edges = new ArrayList<>();
                    for (int c = 1; c < cols; c++) {
                        if (left[c] == Float.MAX_VALUE || right[c - 1] == 0) continue;
                        edges.add((right[c - 1] + left[c]) / 2f);
                    }
                    best = edges;
                    bestRows = t.getRowCount();
                }
            }
        }
        return best;
    }

    private static List<List<String>> texts(Table t) {
        List<List<String>> out = new ArrayList<>();
        for (List<RectangularTextContainer> row : t.getRows()) {
            out.add(row.stream().map(c -> c.getText().replace('\r', ' ').replaceAll("\\s+", " ").strip()).toList());
        }
        return out;
    }

    // ---------------------------------------------------------------- clean-up

    static Result clean(List<List<String>> raw, List<String> notes, int pages) {
        int firstData = -1;
        for (int i = 0; i < raw.size(); i++) if (isData(raw.get(i))) { firstData = i; break; }
        if (firstData < 0) throw new InvalidUploadException("No table with numbers was found in this PDF.");

        // The header is the closest row above the first data row that has text and no numbers.
        List<String> header = null;
        for (int i = firstData - 1; i >= 0 && header == null; i--) {
            List<String> r = raw.get(i);
            long filled = r.stream().filter(s -> !s.isEmpty()).count();
            if (filled >= Math.max(2, r.size() / 2) && r.stream().noneMatch(PdfTableReader::isNumber)) header = mendSplitWords(r);
        }
        int width = raw.get(firstData).size();
        if (header == null) {
            header = new ArrayList<>();
            for (int c = 0; c < width; c++) header.add("Column " + (c + 1));
            notes.add("No header row was found, so the columns are named Column 1, Column 2 and so on.");
        }
        header = uniqueNames(header);

        List<List<String>> rows = new ArrayList<>();
        int dropped = 0, joined = 0, repeatedHeaders = 0;
        List<String> lastHeaderSeen = header;
        String totalCheck = null;
        for (int i = firstData; i < raw.size(); i++) {
            List<String> r = pad(raw.get(i), header.size());
            if (uniqueNames(mendSplitWords(r)).equals(lastHeaderSeen)) { repeatedHeaders++; continue; }
            if (isTotal(r)) { totalCheck = checkTotal(r, rows, header); continue; }
            if (isData(r)) { rows.add(new ArrayList<>(r)); continue; }
            if (!rows.isEmpty() && isContinuation(r, rows.get(rows.size() - 1))) {
                List<String> prev = rows.get(rows.size() - 1);
                for (int c = 0; c < r.size(); c++) if (!r.get(c).isEmpty()) prev.set(c, (prev.get(c) + " " + r.get(c)).strip());
                joined++;
                continue;
            }
            if (r.stream().anyMatch(s -> !s.isEmpty())) dropped++;
        }
        if (repeatedHeaders > 0) notes.add("Skipped " + repeatedHeaders + " repeated header " + (repeatedHeaders == 1 ? "row" : "rows") + ".");
        if (joined > 0) notes.add("Joined " + joined + " wrapped " + (joined == 1 ? "line" : "lines") + " back onto the row above.");
        if (dropped > 0) notes.add("Left out " + dropped + (dropped == 1 ? " line" : " lines") + " that are not table rows, such as page footers.");
        if (totalCheck != null) notes.add(totalCheck);

        List<Map<String, Object>> out = new ArrayList<>();
        for (List<String> r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            for (int c = 0; c < header.size(); c++) m.put(header.get(c), normalizeNumber(c < r.size() ? r.get(c) : ""));
            out.add(m);
        }
        return new Result(List.copyOf(header), out, List.copyOf(notes), pages);
    }

    /** A data row has a number and fills at least half its columns. */
    static boolean isData(List<String> r) {
        long filled = r.stream().filter(s -> !s.isEmpty()).count();
        return r.stream().anyMatch(PdfTableReader::isNumber) && filled * 2 >= r.size() && r.stream().noneMatch(s -> PAGE_FOOTER.matcher(s).find());
    }

    /** A wrapped line: no numbers, no footer text, and only in columns that hold text in the row above. */
    private static boolean isContinuation(List<String> r, List<String> prev) {
        if (r.stream().anyMatch(PdfTableReader::isNumber) || r.stream().anyMatch(s -> PAGE_FOOTER.matcher(s).find())) return false;
        boolean any = false;
        for (int c = 0; c < r.size(); c++) {
            if (r.get(c).isEmpty()) continue;
            if (c >= prev.size() || prev.get(c).isEmpty() || isNumber(prev.get(c)) || looksLikeDate(prev.get(c))) return false;
            any = true;
        }
        return any;
    }

    private static boolean isTotal(List<String> r) {
        return r.stream().anyMatch(s -> TOTAL.matcher(s).matches()) && r.stream().anyMatch(PdfTableReader::isNumber);
    }

    /** Compares a "Total" row with the sum of the rows read, column by column. */
    private static String checkTotal(List<String> totalRow, List<List<String>> rows, List<String> header) {
        List<String> results = new ArrayList<>();
        for (int c = 0; c < totalRow.size() && c < header.size(); c++) {
            if (!isNumber(totalRow.get(c))) continue;
            BigDecimal stated = toNumber(totalRow.get(c));
            BigDecimal sum = BigDecimal.ZERO;
            for (List<String> r : rows) if (c < r.size() && isNumber(r.get(c))) sum = sum.add(toNumber(r.get(c)));
            boolean ok = stated != null && stated.compareTo(sum) == 0;
            results.add(ok ? "the " + header.get(c) + " total of " + totalRow.get(c) + " matches the rows read"
                    : "the PDF's " + header.get(c) + " total is " + totalRow.get(c) + " but the rows read add up to "
                    + sum.toPlainString() + ", so some rows may be missing or misread");
        }
        if (results.isEmpty()) return null;
        String sentence = String.join("; ", results);
        return "Left out the total row: " + sentence + ".";
    }

    static boolean isNumber(String s) { return s != null && !s.isEmpty() && NUMBER.matcher(s.strip()).matches(); }

    private static boolean looksLikeDate(String s) {
        return s.matches("\\d{1,4}[-/.]\\d{1,2}[-/.]\\d{1,4}") || s.matches("(?i)\\d{1,2}\\s+[a-z]{3,9}\\.?\\s+\\d{2,4}");
    }

    static BigDecimal toNumber(String s) {
        String t = s.strip().replaceAll("[$£€₹,\\s]", "");
        boolean negative = t.startsWith("(") && t.endsWith(")");
        t = t.replace("(", "").replace(")", "");
        try {
            BigDecimal v = new BigDecimal(t);
            return negative ? v.negate() : v;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** "1,234.50" becomes "1234.50" so the analytics read it as a number; anything else stays as written. */
    static String normalizeNumber(String s) {
        return US_THOUSANDS.matcher(s).matches() ? s.replace(",", "") : s;
    }

    /**
     * A header word cut by a column edge ("Description Amo" | "unt") is put back together in the right-hand column:
     * the edges are learned from the values, and a left-aligned heading over right-aligned numbers can straddle one.
     */
    static List<String> mendSplitWords(List<String> r) {
        List<String> out = new ArrayList<>(r);
        for (int c = 0; c + 1 < out.size(); c++) {
            String left = out.get(c), right = out.get(c + 1);
            if (left.isEmpty() || right.isEmpty() || !Character.isLowerCase(right.charAt(0))) continue;
            int cut = left.lastIndexOf(' ');
            String fragment = left.substring(cut + 1);
            if (!fragment.chars().allMatch(Character::isLetter)) continue;
            out.set(c, cut < 0 ? "" : left.substring(0, cut).strip());
            out.set(c + 1, fragment + right);
        }
        return out;
    }

    private static List<String> pad(List<String> r, int width) {
        if (r.size() >= width) return r.subList(0, width);
        List<String> out = new ArrayList<>(r);
        while (out.size() < width) out.add("");
        return out;
    }

    private static List<String> uniqueNames(List<String> names) {
        List<String> out = new ArrayList<>();
        for (int c = 0; c < names.size(); c++) {
            String n = names.get(c).isEmpty() ? "Column " + (c + 1) : names.get(c);
            String candidate = n;
            for (int k = 2; out.contains(candidate); k++) candidate = n + " " + k;
            out.add(candidate);
        }
        return out;
    }

    static String lower(String s) { return s.toLowerCase(Locale.ROOT); }
}
