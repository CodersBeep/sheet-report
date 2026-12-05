package com.sheetreport.analytics;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class DateParserTest {

    @Test void readsMonthNamesAsBankStatementsWriteThem() {
        LocalDate sep1 = LocalDate.of(2026, 9, 1);
        assertEquals(sep1, DateParser.parse("01 Sep 2026", false));
        assertEquals(sep1, DateParser.parse("1-Sep-26", false));
        assertEquals(sep1, DateParser.parse("1 September 2026", false));
        assertEquals(sep1, DateParser.parse("Sep 1, 2026", false));
        assertEquals(sep1, DateParser.parse("sept. 1 2026", false));
        assertEquals(LocalDate.of(2026, 5, 31), DateParser.parse("31 May 2026", false));
    }

    @Test void rejectsWhatIsNotADate() {
        assertNull(DateParser.parse("31 Feb 2026", false));
        assertNull(DateParser.parse("Office rent", false));
        assertNull(DateParser.parse("12 Monkeys 2026", false));
    }

    @Test void keepsTheNumericFormats() {
        assertEquals(LocalDate.of(2026, 8, 28), DateParser.parse("8/28/2026", false));
        assertEquals(LocalDate.of(2026, 8, 28), DateParser.parse("2026-08-28", false));
    }
}
