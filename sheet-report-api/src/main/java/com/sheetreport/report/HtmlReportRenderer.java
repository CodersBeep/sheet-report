package com.sheetreport.report;

import com.sheetreport.analytics.MetricResult;
import com.sheetreport.branding.BrandingValidator;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * Builds the self-contained HTML page that the headless browser prints to PDF: inline CSS, server-drawn SVG charts,
 * no scripts and no network. Every user-supplied string is escaped. Values are already computed in the specification;
 * nothing here calculates a business figure (only chart geometry).
 */
final class HtmlReportRenderer {

    private static final String[] COLORS = {"#257de0", "#f47230", "#00b894"};
    private static final int MAX_SERIES = COLORS.length;
    private static final int LABEL_LIMIT = 28;
    private static final int MAX_X_LABELS = 12;
    private static final String NEUTRAL = "#5b6678";
    private static final DateTimeFormatter US_DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US);

    private HtmlReportRenderer() { }

    static String render(ReportSpecification spec, boolean watermark) {
        // Branding values are user-supplied and land inside <style>, so only strictly validated values are used.
        var brand = spec.getBranding();
        String accent = brand != null && BrandingValidator.isValidColor(brand.getPrimaryColor()) ? brand.getPrimaryColor() : "#2a56e8";
        String font = brand != null && BrandingValidator.isValidFont(brand.getFontFamily()) ? brand.getFontFamily() : "Arial, sans-serif";
        String logo = brand != null && BrandingValidator.isValidLogo(brand.getLogoUrl()) ? brand.getLogoUrl() : null;
        StringBuilder html = new StringBuilder("<!doctype html><html><head><meta charset=\"utf-8\"><style>"
                + "body{font-family:" + font + ";margin:0;color:#172033;font-size:13px;line-height:1.45}"
                + "h1{margin:0;font-size:26px}"
                + ".rep-head{display:flex;justify-content:space-between;align-items:center;gap:24px;border-bottom:3px solid " + accent + ";padding-bottom:16px;margin-bottom:8px;break-after:avoid}"
                + ".rep-head img{max-height:48px;max-width:180px;object-fit:contain}"
                + ".period{color:" + NEUTRAL + ";font-size:13px;margin:0 0 4px;break-after:avoid}"
                + "h2{font-size:16px;margin:0 0 12px;break-after:avoid}"
                + ".compared{color:" + NEUTRAL + ";font-size:12px;margin:-8px 0 12px}"
                + "section{margin:20px 0;padding:16px;border:1px solid #d9e0ec;border-radius:8px;break-inside:avoid}"
                + "section.tbl{break-inside:auto}"
                + "p{margin:0 0 10px}"
                + ".mark{text-align:center;color:#8a93a3;font-size:11px;margin-top:24px}"
                + ".warn{color:#8a5a00;font-size:12px;margin:6px 0 0}"
                + ".kpis{display:flex;gap:16px;flex-wrap:wrap}"
                + ".kpi{padding:12px 16px;background:#f3f6fb;border-radius:6px;break-inside:avoid}"
                + ".kpi small{display:block;color:" + NEUTRAL + "}"
                + ".kpi b{font-size:22px;font-variant-numeric:tabular-nums}"
                + ".kpi .cmp{display:block;margin-top:2px;font-size:12px;color:" + NEUTRAL + "}"
                + ".legend{display:flex;gap:16px;flex-wrap:wrap;font-size:12px;margin:0 0 8px;color:#172033}"
                + ".legend i{display:inline-block;width:10px;height:10px;border-radius:2px;margin-right:6px}"
                + ".dropped{color:#8a5a00;font-size:12px;margin:6px 0 0}"
                + "svg{display:block;max-width:100%;height:auto}"
                + "table.grid{width:100%;border-collapse:collapse;font-size:12px}"
                + "table.grid th{text-align:right;border-bottom:2px solid #c3cddd;padding:6px 8px;font-weight:700}"
                + "table.grid th:first-child,table.grid td:first-child{text-align:left}"
                + "table.grid td{padding:5px 8px;text-align:right;font-variant-numeric:tabular-nums}"
                + "table.grid thead{display:table-header-group}"
                + "table.grid tr{break-inside:avoid}"
                + "table.grid tbody tr:nth-child(even){background:#f3f6fb}"
                + "table.grid tr.total td{font-weight:700;border-top:2px solid #c3cddd;background:#fff}"
                + ".notes{border-left:4px solid " + accent + ";background:#f8fafc;padding:10px 14px;border-radius:0 6px 6px 0}"
                + "</style></head><body>");
        html.append("<div class=\"rep-head\"><h1>").append(escape(spec.getTitle())).append("</h1>");
        if (logo != null) html.append("<img alt=\"\" src=\"").append(logo).append("\">");
        html.append("</div>");
        String period = periodLine(spec.getPeriodStart(), spec.getPeriodEnd());
        if (period != null) html.append("<p class=\"period\">").append(escape(period)).append("</p>");
        if (spec.getSections() != null) {
            for (ReportSpecification.Section section : spec.getSections()) appendSection(html, spec, section);
        }
        if (watermark) html.append("<p class=\"mark\">Made with SheetReport &middot; Upgrade to remove this footer</p>");
        return html.append("</body></html>").toString();
    }

    private static void appendSection(StringBuilder html, ReportSpecification spec, ReportSpecification.Section s) {
        boolean notes = "notes".equalsIgnoreCase(s.getType());
        if (notes && (s.getText() == null || s.getText().isBlank())) return; // nothing to show, no empty box
        boolean table = s.getSeries() != null && "table".equalsIgnoreCase(s.getType());
        html.append(table ? "<section class=\"tbl\">" : "<section>").append("<h2>").append(escape(s.getTitle())).append("</h2>");
        if (s.getCurrentPeriodLabel() != null && !s.getCurrentPeriodLabel().isBlank()) {
            html.append("<p class=\"compared\">").append(escape(s.getCurrentPeriodLabel()));
            if (s.getPreviousPeriodLabel() != null && !s.getPreviousPeriodLabel().isBlank()) {
                html.append(" compared with ").append(escape(s.getPreviousPeriodLabel()));
            }
            html.append("</p>");
        }
        if (s.getMetrics() != null) {
            html.append("<div class=\"kpis\">");
            for (MetricResult m : s.getMetrics()) {
                html.append("<div class=\"kpi\"><small>").append(escape(m.getName())).append("</small><b>")
                        .append(escape(MetricFormat.format(m.getValue(), m.getUnit()))).append("</b>");
                String cmp = comparisonLine(m, s.getPreviousPeriodLabel());
                if (cmp != null) html.append("<span class=\"cmp\">").append(escape(cmp)).append("</span>");
                html.append("</div>");
            }
            html.append("</div>");
        } else if (s.getSeries() != null) {
            if (table) html.append(tableHtml(spec, s));
            else if (s.getGroupBy() != null && !s.getGroupBy().isBlank()) html.append(groupedChart(spec, s));
            else html.append(legacyChartSvg(s));
        } else if (s.getText() != null) {
            String text = s.getText().replace("\r\n", "\n").replace("\r", "\n");
            if (notes) {
                html.append("<div class=\"notes\">").append(escape(text.strip()).replace("\n", "<br>")).append("</div>");
            } else {
                for (String para : text.split("\n\\s*\n")) {
                    if (!para.isBlank()) html.append("<p>").append(escape(para.strip().replaceAll("\\s*\n\\s*", " "))).append("</p>");
                }
            }
        }
        if (s.getWarnings() != null) {
            for (String w : s.getWarnings()) html.append("<p class=\"warn\">").append(escape(w)).append("</p>");
        }
        html.append("</section>");
    }

    // ---- period and KPI comparison text ------------------------------------------------------------------

    /** "Jan 4, 2026 – Aug 20, 2026"; one date when both are equal; null when neither is known. */
    static String periodLine(String start, String end) {
        String a = usDate(start), b = usDate(end);
        if (a == null && b == null) return null;
        if (a == null || b == null || a.equals(b)) return a != null ? a : b;
        return a + " \u2013 " + b;
    }

    private static String usDate(String iso) {
        if (iso == null || iso.isBlank()) return null;
        try {
            return LocalDate.parse(iso.trim()).format(US_DATE);
        } catch (java.time.format.DateTimeParseException e) {
            return iso.trim();
        }
    }

    /** Neutral comparison text for a KPI, or null when there is nothing to compare. */
    static String comparisonLine(MetricResult m, String previousLabel) {
        String vs = previousLabel == null || previousLabel.isBlank() ? "previous period" : previousLabel;
        if (m.getChange() != null) {
            int sign = m.getChange().signum();
            if (sign == 0) return "No change vs " + vs;
            String amount = new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.US)).format(m.getChange().abs());
            String unit = "pts".equalsIgnoreCase(m.getChangeUnit()) ? " pts" : "%";
            return (sign > 0 ? "\u25B2 " : "\u25BC ") + amount + unit + " vs " + vs;
        }
        if (m.getPreviousValue() != null) return "Previous: " + MetricFormat.format(m.getPreviousValue(), m.getUnit());
        return null;
    }

    // ---- number formatting -------------------------------------------------------------------------------

    static String formatNumber(BigDecimal v) {
        return v == null ? "" : new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.US)).format(v);
    }

    /** KPI revenue and cost columns across the report: always money. */
    static List<String> kpiMoneyColumns(ReportSpecification spec) {
        List<String> cols = new java.util.ArrayList<>();
        if (spec.getSections() != null) for (var sec : spec.getSections()) {
            if (sec.getRevenueColumn() != null) cols.add(sec.getRevenueColumn());
            if (sec.getCostColumn() != null) cols.add(sec.getCostColumn());
        }
        return cols;
    }

    /** One formatter per series: currency only for money columns (see MoneyColumns), plain numbers otherwise. */
    static List<Function<BigDecimal, String>> seriesFormatters(ReportSpecification spec, List<ReportSpecification.Series> series) {
        String currency = spec.getCurrency();
        List<String> kpi = kpiMoneyColumns(spec);
        List<Function<BigDecimal, String>> out = new java.util.ArrayList<>();
        for (var se : series) {
            boolean money = currency != null && !currency.isBlank() && MoneyColumns.isMoney(se.getName(), kpi);
            out.add(money ? v -> MetricFormat.format(v, currency) : HtmlReportRenderer::formatNumber);
        }
        return out;
    }

    /** The value axis shows currency only when every charted series is money. */
    static Function<BigDecimal, String> axisFormatter(ReportSpecification spec, List<ReportSpecification.Series> shown) {
        String currency = spec.getCurrency();
        List<String> kpi = kpiMoneyColumns(spec);
        boolean money = currency != null && !currency.isBlank() && !shown.isEmpty()
                && shown.stream().allMatch(se -> MoneyColumns.isMoney(se.getName(), kpi));
        return money ? v -> MetricFormat.format(v, currency) : HtmlReportRenderer::formatNumber;
    }

    // ---- tables ------------------------------------------------------------------------------------------

    private static String tableHtml(ReportSpecification spec, ReportSpecification.Section s) {
        List<String> labels = s.getLabels() == null ? List.of() : s.getLabels();
        List<ReportSpecification.Series> series = s.getSeries();
        if (labels.isEmpty() || series.isEmpty()) return "<p>No data to show.</p>";
        List<Function<BigDecimal, String>> fmts = seriesFormatters(spec, series);
        StringBuilder t = new StringBuilder("<table class=\"grid\"><thead><tr><th>")
                .append(escape(s.getGroupBy() == null || s.getGroupBy().isBlank() ? "Group" : s.getGroupBy())).append("</th>");
        for (var se : series) t.append("<th>").append(escape(se.getName())).append("</th>");
        t.append("</tr></thead><tbody>");
        for (int i = 0; i < labels.size(); i++) {
            t.append("<tr><td>").append(escape(labels.get(i))).append("</td>");
            for (var se : series) t.append("<td>").append(cell(se.getValues(), i, fmts.get(series.indexOf(se)))).append("</td>");
            t.append("</tr>");
        }
        if (s.getTotals() != null && !s.getTotals().isEmpty()) {
            t.append("<tr class=\"total\"><td>Total</td>");
            for (int j = 0; j < series.size(); j++) t.append("<td>").append(cell(s.getTotals(), j, fmts.get(j))).append("</td>");
            t.append("</tr>");
        }
        return t.append("</tbody></table>").toString();
    }

    private static String cell(List<BigDecimal> values, int i, Function<BigDecimal, String> fmt) {
        BigDecimal v = values != null && i < values.size() ? values.get(i) : null;
        return v == null ? "&ndash;" : escape(fmt.apply(v));
    }

    // ---- grouped charts ----------------------------------------------------------------------------------

    private static String groupedChart(ReportSpecification spec, ReportSpecification.Section s) {
        List<String> labels = s.getLabels() == null ? List.of() : s.getLabels();
        List<ReportSpecification.Series> all = s.getSeries();
        if (labels.isEmpty() || all.isEmpty()) return "<p>No data to chart.</p>";
        List<ReportSpecification.Series> shown = all.size() > MAX_SERIES ? all.subList(0, MAX_SERIES) : all;
        Function<BigDecimal, String> axis = axisFormatter(spec, shown);
        List<Function<BigDecimal, String>> fmts = seriesFormatters(spec, shown);
        double min = 0, max = 0;
        boolean any = false;
        for (var se : shown) {
            if (se.getValues() == null) continue;
            for (var v : se.getValues()) {
                if (v == null) continue;
                any = true;
                min = Math.min(min, v.doubleValue());
                max = Math.max(max, v.doubleValue());
            }
        }
        if (!any || max == min) return "<p>No data to chart.</p>";
        boolean period = s.getGroupBy().equalsIgnoreCase(spec.getPeriodColumn())
                || ((spec.getPeriodColumn() == null || spec.getPeriodColumn().isBlank()) && "line".equalsIgnoreCase(s.getChartType()));
        StringBuilder out = new StringBuilder("<div class=\"legend\">");
        for (int j = 0; j < shown.size(); j++) {
            out.append("<span><i style=\"background:").append(COLORS[j]).append("\"></i>").append(escape(shown.get(j).getName())).append("</span>");
        }
        out.append("</div>");
        out.append(period ? lineChart(labels, shown, min, max, axis) : barChart(labels, shown, min, max, fmts));
        if (all.size() > MAX_SERIES) {
            out.append("<p class=\"dropped\">Showing the first ").append(MAX_SERIES).append(" of ").append(all.size())
                    .append(" series. The others are not charted.</p>");
        }
        return out.toString();
    }

    /** Horizontal bars: category labels on the left, value at the end of each bar. */
    private static String barChart(List<String> labels, List<ReportSpecification.Series> series, double min, double max, List<Function<BigDecimal, String>> fmts) {
        int k = series.size(), n = labels.size();
        int w = 640, labelW = 190, plotX = labelW + 8, plotW = w - plotX - 90, barH = 12, gap = 2;
        int rowH = k * (barH + gap) + 8, h = n * rowH + 8;
        double zero = plotX + (0 - min) / (max - min) * plotW;
        StringBuilder g = svgOpen(w, h);
        g.append(f("<line x1=\"%.1f\" y1=\"0\" x2=\"%.1f\" y2=\"%d\" stroke=\"#999\"/>", zero, zero, h));
        for (int i = 0; i < n; i++) {
            int y0 = 4 + i * rowH;
            g.append(f("<text x=\"%d\" y=\"%.1f\" text-anchor=\"end\" fill=\"#172033\">%s</text>", labelW, y0 + k * (barH + gap) / 2.0 + 4, escape(truncate(labels.get(i)))));
            for (int j = 0; j < k; j++) {
                var vals = series.get(j).getValues();
                if (vals == null || i >= vals.size() || vals.get(i) == null) continue;
                double v = vals.get(i).doubleValue();
                double x = plotX + (v - min) / (max - min) * plotW;
                double bx = Math.min(x, zero), bw = Math.max(Math.abs(x - zero), 0.5);
                int by = y0 + j * (barH + gap);
                g.append(f("<rect x=\"%.1f\" y=\"%d\" width=\"%.1f\" height=\"%d\" fill=\"%s\"/>", bx, by, bw, barH, COLORS[j]));
                boolean neg = v < 0;
                g.append(f("<text x=\"%.1f\" y=\"%d\" text-anchor=\"%s\" fill=\"#172033\">%s</text>", neg ? x - 4 : x + 4, by + barH - 2, neg ? "end" : "start", escape(fmts.get(j).apply(vals.get(i)))));
            }
        }
        return g.append("</svg>").toString();
    }

    /** Line chart over time buckets: nice y ticks, markers, a gap wherever a value is null. */
    private static String lineChart(List<String> labels, List<ReportSpecification.Series> series, double min, double max, Function<BigDecimal, String> fmt) {
        int n = labels.size();
        int w = 640, h = 300, left = 80, right = 24, top = 14, bottom = 36;
        List<Double> ticks = niceTicks(min, max);
        double lo = ticks.get(0), hi = ticks.get(ticks.size() - 1);
        double plotW = w - left - right, plotH = h - top - bottom;
        StringBuilder g = svgOpen(w, h);
        for (double t : ticks) {
            double y = top + plotH - (t - lo) / (hi - lo) * plotH;
            g.append(f("<line x1=\"%d\" y1=\"%.1f\" x2=\"%.1f\" y2=\"%.1f\" stroke=\"%s\"/>", left, y, left + plotW, y, t == 0 ? "#999" : "#e3e8f0"));
            g.append(f("<text x=\"%d\" y=\"%.1f\" text-anchor=\"end\" fill=\"#5b6678\">%s</text>", left - 8, y + 4, escape(fmt.apply(BigDecimal.valueOf(t)))));
        }
        int step = (int) Math.ceil(n / (double) MAX_X_LABELS);
        for (int i = 0; i < n; i += step) {
            g.append(f("<text x=\"%.1f\" y=\"%d\" text-anchor=\"middle\" fill=\"#5b6678\">%s</text>", xAt(i, n, left, plotW), h - 14, escape(labels.get(i))));
        }
        for (int j = 0; j < series.size(); j++) {
            var vals = series.get(j).getValues();
            if (vals == null) continue;
            String color = COLORS[j];
            StringBuilder run = new StringBuilder(), dots = new StringBuilder();
            for (int i = 0; i <= n; i++) {
                BigDecimal v = i < n && i < vals.size() ? vals.get(i) : null;
                if (v == null) { // a null ends the current run of connected points
                    String pts = run.toString().trim();
                    if (pts.contains(" ")) g.append("<polyline fill=\"none\" stroke=\"" + color + "\" stroke-width=\"2\" points=\"" + pts + "\"/>");
                    run.setLength(0);
                    continue;
                }
                double x = xAt(i, n, left, plotW), y = top + plotH - (v.doubleValue() - lo) / (hi - lo) * plotH;
                run.append(f("%.1f,%.1f ", x, y));
                dots.append(f("<circle cx=\"%.1f\" cy=\"%.1f\" r=\"3\" fill=\"%s\"/>", x, y, color));
            }
            g.append(dots);
        }
        return g.append("</svg>").toString();
    }

    private static double xAt(int i, int n, int left, double plotW) {
        return n == 1 ? left + plotW / 2 : left + plotW * (i + .5) / n;
    }

    /** Round gridline values from 0 up to just above max, e.g. max 173725 gives 0, 50000, 100000, 150000, 200000. */
    static List<Double> niceTicks(double max) { return niceTicks(0, max); }

    static List<Double> niceTicks(double min, double max) {
        double lo = Math.min(0, min), hi = Math.max(0, max);
        if (hi == lo) return List.of(0.0, 1.0);
        double raw = (hi - lo) / 4, exp = Math.pow(10, Math.floor(Math.log10(raw))), f = raw / exp;
        double step = (f <= 1 ? 1 : f <= 2 ? 2 : f <= 5 ? 5 : 10) * exp;
        long from = (long) Math.floor(lo / step + 1e-9), to = (long) Math.ceil(hi / step - 1e-9);
        List<Double> ticks = new ArrayList<>();
        for (long i = from; i <= to; i++) ticks.add(Math.round(i * step * 1e9) / 1e9);
        return ticks;
    }

    static String truncate(String label) {
        if (label == null) return "";
        return label.length() <= LABEL_LIMIT ? label : label.substring(0, LABEL_LIMIT - 1).stripTrailing() + "\u2026";
    }

    // ---- legacy chart (no groupBy): one point per source row ----------------------------------------------

    /** Server-side SVG so the PDF needs no scripts or network access. Bar chart for BAR, polyline for LINE. */
    static String legacyChartSvg(ReportSpecification.Section s) {
        int w = 640, h = 280, left = 60, bottom = 30, top = 10;
        List<String> labels = s.getLabels() == null ? List.of() : s.getLabels();
        double max = 0;
        for (var series : s.getSeries()) if (series.getValues() != null) for (var v : series.getValues()) if (v != null) max = Math.max(max, v.doubleValue());
        if (max <= 0 || labels.isEmpty()) return "<p>No data to chart.</p>";
        int n = labels.size(), k = s.getSeries().size();
        double plotW = w - left - 10, plotH = h - top - bottom, slot = plotW / n;
        boolean line = "line".equalsIgnoreCase(s.getChartType());
        StringBuilder g = svgOpen(w, h);
        g.append(f("<line x1=\"%d\" y1=\"%d\" x2=\"%d\" y2=\"%.1f\" stroke=\"#999\"/>", left, top, left, top + plotH));
        g.append(f("<text x=\"%d\" y=\"%d\" text-anchor=\"end\">%s</text>", left - 6, top + 10, escape(formatNumber(BigDecimal.valueOf(max)))));
        g.append(f("<text x=\"%d\" y=\"%.1f\" text-anchor=\"end\">0</text>", left - 6, top + plotH));
        for (int i = 0; i < n; i++) {
            g.append(f("<text x=\"%.1f\" y=\"%d\" text-anchor=\"middle\">%s</text>", left + slot * (i + .5), h - 10, escape(labels.get(i))));
        }
        for (int j = 0; j < k; j++) {
            var vals = s.getSeries().get(j).getValues();
            if (vals == null) continue;
            String color = COLORS[j % COLORS.length];
            StringBuilder pts = new StringBuilder();
            for (int i = 0; i < n && i < vals.size(); i++) {
                if (vals.get(i) == null) continue;
                double ph = vals.get(i).doubleValue() / max * plotH;
                if (line) {
                    pts.append(f("%.1f,%.1f ", left + slot * (i + .5), top + plotH - ph));
                } else {
                    double bw = slot * .8 / k;
                    g.append(f("<rect x=\"%.1f\" y=\"%.1f\" width=\"%.1f\" height=\"%.1f\" fill=\"%s\"/>", left + slot * (i + .1) + bw * j, top + plotH - ph, bw, ph, color));
                }
            }
            if (line) g.append("<polyline fill=\"none\" stroke=\"" + color + "\" stroke-width=\"2\" points=\"" + pts + "\"/>");
            g.append(f("<text x=\"%d\" y=\"%d\" fill=\"%s\">%s</text>", left + 10 + j * 140, top + 12, color, escape(s.getSeries().get(j).getName())));
        }
        return g.append("</svg>").toString();
    }

    // ---- helpers -------------------------------------------------------------------------------------------

    private static StringBuilder svgOpen(int w, int h) {
        return new StringBuilder("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + w + " " + h + "\" width=\"" + w + "\" height=\"" + h + "\" font-size=\"11\" font-family=\"Arial, sans-serif\">");
    }

    private static String f(String format, Object... args) { return String.format(Locale.ROOT, format, args); }

    static String escape(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
