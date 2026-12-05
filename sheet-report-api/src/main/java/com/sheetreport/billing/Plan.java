package com.sheetreport.billing;

/** Subscription tiers. Limits are enforced on the server; the UI only displays them. */
public enum Plan {
    FREE("Free", 0, 3, true),
    PRO("Pro", 900, 50, false),
    BUSINESS("Business", 2900, 250, false);

    private final String label;
    private final int priceCentsPerMonth;
    private final int reportsPerMonth;
    private final boolean watermark;

    Plan(String label, int priceCentsPerMonth, int reportsPerMonth, boolean watermark) {
        this.label = label; this.priceCentsPerMonth = priceCentsPerMonth;
        this.reportsPerMonth = reportsPerMonth; this.watermark = watermark;
    }

    public String label() { return label; }
    public int priceCentsPerMonth() { return priceCentsPerMonth; }
    public int reportsPerMonth() { return reportsPerMonth; }
    public boolean watermark() { return watermark; }
    /** One upload split into one report per client (the "client roster"). */
    public boolean clientSplit() { return this == BUSINESS; }

    public static Plan fromString(String value) {
        try { return value == null ? FREE : valueOf(value.toUpperCase(java.util.Locale.ROOT)); }
        catch (IllegalArgumentException e) { return FREE; }
    }
}
