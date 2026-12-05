package com.sheetreport.report;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Currency;
import java.util.Locale;

/** US-style display of a computed value: $845,000, 47.34%, 1,200. Display only: calculations never use these strings. */
public final class MetricFormat {

    private MetricFormat() { }

    /** Money: whole amounts show no decimals ($81,348), anything with cents shows exactly two ($84,882.50). */
    static String money(BigDecimal abs) {
        BigDecimal r = abs.setScale(2, java.math.RoundingMode.HALF_UP);
        boolean whole = r.stripTrailingZeros().scale() <= 0;
        return new DecimalFormat(whole ? "#,##0" : "#,##0.00", DecimalFormatSymbols.getInstance(Locale.US)).format(r);
    }

    public static String format(BigDecimal value, String unit) {
        if (value == null) return "n/a";
        String u = unit == null ? "" : unit.trim();
        DecimalFormatSymbols us = DecimalFormatSymbols.getInstance(Locale.US);
        String number = new DecimalFormat("#,##0.##", us).format(value);
        if (u.equals("%")) return number + "%";
        if (u.matches("[A-Z]{3}")) {
            try {
                String symbol = Currency.getInstance(u).getSymbol(Locale.US);
                boolean negative = value.signum() < 0;
                String abs = money(value.abs());
                String shown = symbol.equals(u) ? u + " " + abs : symbol + abs; // no symbol known: "CHF 1,000"
                return negative ? "-" + shown : shown;
            } catch (IllegalArgumentException notACurrency) { /* fall through to plain number + unit */ }
        }
        if (u.matches("[$\u20ac\u00a3\u00a5\u20b9]")) { // a bare currency symbol typed by the user: "$1,000", "-$500"
            String abs = money(value.abs());
            return (value.signum() < 0 ? "-" : "") + u + abs;
        }
        return u.isEmpty() ? number : number + " " + u;
    }
}
