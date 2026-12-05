package com.sheetreport.analytics;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Size of a time bucket. A bucket is identified by its first day. */
public enum Granularity {
    MONTH("month"), QUARTER("quarter"), YEAR("year");

    private static final DateTimeFormatter MONTH_LABEL = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US);

    private final String word;

    Granularity(String word) { this.word = word; }

    /** "month", "quarter" or "year", for sentences. */
    public String word() { return word; }

    /** Anything missing or unknown means MONTH. */
    public static Granularity from(String value) {
        if (value == null) return MONTH;
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return MONTH;
        }
    }

    public LocalDate start(LocalDate d) {
        return switch (this) {
            case MONTH -> d.withDayOfMonth(1);
            case QUARTER -> LocalDate.of(d.getYear(), ((d.getMonthValue() - 1) / 3) * 3 + 1, 1);
            case YEAR -> LocalDate.of(d.getYear(), 1, 1);
        };
    }

    public LocalDate next(LocalDate bucketStart) {
        return switch (this) {
            case MONTH -> bucketStart.plusMonths(1);
            case QUARTER -> bucketStart.plusMonths(3);
            case YEAR -> bucketStart.plusYears(1);
        };
    }

    public LocalDate previous(LocalDate bucketStart) {
        return switch (this) {
            case MONTH -> bucketStart.minusMonths(1);
            case QUARTER -> bucketStart.minusMonths(3);
            case YEAR -> bucketStart.minusYears(1);
        };
    }

    /** Jan 2026, Q1 2026 or 2026. */
    public String label(LocalDate bucketStart) {
        return switch (this) {
            case MONTH -> MONTH_LABEL.format(bucketStart);
            case QUARTER -> "Q" + ((bucketStart.getMonthValue() - 1) / 3 + 1) + " " + bucketStart.getYear();
            case YEAR -> String.valueOf(bucketStart.getYear());
        };
    }
}
