package com.sheetreport.analytics;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads dates from spreadsheet cells. Accepts ISO yyyy-MM-dd (with or without a time), yyyy/MM/dd, M/d/yyyy and M/d/yy.
 * Slash dates are read in US order (month first) unless some value in the column has a first component above 12,
 * in which case the whole column is read day first and the caller is told the order was inferred.
 */
public final class DateParser {

    private static final Pattern ISO = Pattern.compile("^(\\d{4})-(\\d{1,2})-(\\d{1,2})(?:[T ].*)?$");
    private static final Pattern YEAR_FIRST = Pattern.compile("^(\\d{4})/(\\d{1,2})/(\\d{1,2})(?:[T ].*)?$");
    private static final Pattern SLASH = Pattern.compile("^(\\d{1,2})/(\\d{1,2})/(\\d{4}|\\d{2})(?:[T ].*)?$");

    private DateParser() { }

    /** dates is aligned with the input; null where a cell is blank or not a readable date. */
    public record ColumnDates(List<LocalDate> dates, int unreadable, boolean dayFirstInferred) { }

    public static ColumnDates parseColumn(List<Object> raw) {
        boolean dayFirst = false;
        for (Object o : raw) {
            Matcher m = SLASH.matcher(text(o));
            if (m.matches() && Integer.parseInt(m.group(1)) > 12) {
                dayFirst = true;
                break;
            }
        }
        List<LocalDate> dates = new ArrayList<>(raw.size());
        int unreadable = 0;
        for (Object o : raw) {
            LocalDate d = parse(o, dayFirst);
            if (d == null) unreadable++;
            dates.add(d);
        }
        return new ColumnDates(dates, unreadable, dayFirst);
    }

    /** Parses one cell; null when blank or not a date. dayFirst only affects dd/MM/yyyy style values. */
    public static LocalDate parse(Object value, boolean dayFirst) {
        if (value == null) return null;
        if (value instanceof LocalDate d) return d;
        if (value instanceof LocalDateTime dt) return dt.toLocalDate();
        if (value instanceof java.sql.Date sd) return sd.toLocalDate();
        if (value instanceof java.util.Date ud) return ud.toInstant().atOffset(ZoneOffset.UTC).toLocalDate();
        String t = text(value);
        if (t.isEmpty()) return null;
        try {
            Matcher m = ISO.matcher(t);
            if (m.matches()) return LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
            m = YEAR_FIRST.matcher(t);
            if (m.matches()) return LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
            m = SLASH.matcher(t);
            if (m.matches()) {
                int a = Integer.parseInt(m.group(1));
                int b = Integer.parseInt(m.group(2));
                int y = Integer.parseInt(m.group(3));
                if (m.group(3).length() == 2) y += 2000;
                return dayFirst ? LocalDate.of(y, b, a) : LocalDate.of(y, a, b);
            }
        } catch (java.time.DateTimeException invalid) {
            return null; // e.g. 2026-02-31 or month 13
        }
        return null;
    }

    private static String text(Object o) {
        return o == null ? "" : o.toString().trim();
    }
}
