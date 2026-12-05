package com.sheetreport.report;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Titles that follow the report's period. A title may contain {@value #PLACEHOLDER}, which is filled in with the
 * period each time the report is built ("Invoices {period}" → "Invoices Jan–Sep 2026").
 */
public final class ReportTitle {

    public static final String PLACEHOLDER = "{period}";

    private static final String MONTH = "(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|June?|July?|Aug(?:ust)?"
            + "|Sep(?:t(?:ember)?)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)";
    private static final String YEAR = "(?:19|20)\\d{2}";
    private static final String POINT = "(?:" + MONTH + "\\.?(?:[ ,']+" + YEAR + ")?|Q[1-4](?:[ ']+" + YEAR + ")?|" + YEAR + ")";
    private static final String SEP = "\\s*(?:-|–|—|to|through)\\s*";
    /** A written period such as "Jan-Aug 2026", "January 2026", "Q3 2026", "2025 to 2026". */
    private static final Pattern WRITTEN_PERIOD = Pattern.compile(
            "\\b" + POINT + "(?:" + SEP + POINT + ")?\\b", Pattern.CASE_INSENSITIVE);
    private static final DateTimeFormatter MON = DateTimeFormatter.ofPattern("MMM", Locale.US);
    private static final DateTimeFormatter MON_YEAR = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US);

    private ReportTitle() { }

    /**
     * For a title saved to be rebuilt: replaces the first written period with the placeholder, so the next run
     * doesn't repeat last month's dates. A lone month name without a year or range ("May Foods") is left alone.
     */
    public static String withPlaceholder(String title) {
        if (title == null || title.contains(PLACEHOLDER)) return title;
        Matcher m = WRITTEN_PERIOD.matcher(title);
        while (m.find()) {
            String found = m.group();
            boolean datelike = found.matches(".*\\d.*") || found.matches("(?i).*" + SEP + ".*");
            if (datelike) return title.substring(0, m.start()) + PLACEHOLDER + title.substring(m.end());
        }
        return title;
    }

    /** Fills in the placeholder; with no period, removes it and tidies what's left. */
    public static String resolve(String title, String periodStart, String periodEnd) {
        if (title == null || !title.contains(PLACEHOLDER)) return title;
        String label = label(periodStart, periodEnd);
        if (!label.isEmpty()) return title.replace(PLACEHOLDER, label);
        String tidy = title.replace(PLACEHOLDER, "")
                .replaceAll("\\(\\s*\\)", "")
                .replaceAll("\\s{2,}", " ")
                .replaceAll("^[\\s\\-–—:|,]+|[\\s\\-–—:|,]+$", "")
                .strip();
        return tidy.isEmpty() ? "Report" : tidy;
    }

    /** "Sep 2026", "Jan–Sep 2026", or "Nov 2025 – Feb 2026"; empty when the dates are missing. */
    static String label(String periodStart, String periodEnd) {
        LocalDate start;
        LocalDate end;
        try {
            if (periodStart == null || periodEnd == null) return "";
            start = LocalDate.parse(periodStart);
            end = LocalDate.parse(periodEnd);
        } catch (DateTimeParseException e) {
            return "";
        }
        if (start.getYear() == end.getYear() && start.getMonth() == end.getMonth()) return MON_YEAR.format(end);
        if (start.getYear() == end.getYear()) return MON.format(start) + "–" + MON_YEAR.format(end);
        return MON_YEAR.format(start) + " – " + MON_YEAR.format(end);
    }
}
