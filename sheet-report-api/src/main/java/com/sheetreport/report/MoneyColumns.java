package com.sheetreport.report;

import java.util.Collection;
import java.util.regex.Pattern;

/**
 * The one rule for "is this column money?" (the UI mirrors it in shared/units.ts: keep them in step).
 * Money when it is a KPI revenue or cost column, or its name says so; never when the name says count/quantity.
 */
public final class MoneyColumns {

    private static final Pattern COUNT = Pattern.compile("\\b(hours?|hrs?|units|qty|quantity|count|days?|number of)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern MONEY = Pattern.compile(
            "[$€£¥₹]|\\b(USD|EUR|GBP|INR|JPY|CAD|AUD|CHF|CNY)\\b"
                    + "|\\b(amount|revenue|cost|price|sales|expense|profit|fee)s?\\b"
                    // A bare "Total" or "Value" may be a score or a count; a named total is money.
                    + "|\\b(order|invoice|grand|line|sub) ?totals?\\b|\\bsubtotals?\\b", Pattern.CASE_INSENSITIVE);

    /** Counts and money add up; scores, rates, ratings and ranks do not ("share of total" means nothing for them). */
    public static boolean isAdditive(String name, Collection<String> kpiColumns) {
        return isMoney(name, kpiColumns) || (name != null && COUNT.matcher(name).find());
    }

    private MoneyColumns() { }

    public static boolean isMoney(String name, Collection<String> kpiColumns) {
        if (name == null || name.isBlank()) return false;
        String n = name.trim();
        if (kpiColumns != null && kpiColumns.stream().anyMatch(c -> c != null && c.trim().equalsIgnoreCase(n))) return true;
        if (COUNT.matcher(n).find()) return false;
        return MONEY.matcher(n).find();
    }
}
