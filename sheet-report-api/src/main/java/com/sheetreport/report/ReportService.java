package com.sheetreport.report;

import org.springframework.stereotype.Service;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sheetreport.branding.BrandingValidator;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

@Service
public class ReportService {

    private record Stored(UUID workspaceId, ReportSpecification spec) { }

    private final Map<String, Stored> reportStorage = new ConcurrentHashMap<>();
    private final ReportVersionRepository repository;
    private final ObjectMapper objectMapper;

    public ReportService() {
        this(null, new ObjectMapper());
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ReportService(ReportVersionRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    public record ReportSummary(String id, String title, java.time.OffsetDateTime createdAt) { }

    public String createReport(UUID workspaceId, ReportSpecification spec) {
        UUID id = UUID.randomUUID();
        if (repository != null) {
            try {
                ReportVersionEntity entity = new ReportVersionEntity();
                entity.setId(id);
                entity.setWorkspaceId(workspaceId);
                entity.setTitle(spec.getTitle() == null || spec.getTitle().isBlank() ? "Untitled report" : spec.getTitle());
                entity.setContentJson(objectMapper.writeValueAsString(spec));
                repository.save(entity);
            } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                throw new IllegalStateException("Could not serialise report", e);
            }
        }
        reportStorage.put(id.toString(), new Stored(workspaceId, spec));
        return id.toString();
    }

    public java.util.List<ReportSummary> listReports(UUID workspaceId) {
        if (repository == null) return java.util.List.of();
        return repository.findTop50ByWorkspaceIdOrderByCreatedAtDesc(workspaceId).stream()
                .map(e -> new ReportSummary(e.getId().toString(), e.getTitle(), e.getCreatedAt())).toList();
    }

    /** The report, only if it belongs to the given workspace; otherwise null (same as not found). */
    public ReportSpecification getReport(UUID workspaceId, String id) {
        Stored s = lookup(id);
        return s != null && s.workspaceId().equals(workspaceId) ? s.spec() : null;
    }

    /** For trusted background work (the export worker) that already passed an authorisation check. */
    public ReportSpecification getReportUnscoped(String id) {
        Stored s = lookup(id);
        return s == null ? null : s.spec();
    }

    public java.util.Optional<UUID> workspaceOf(String id) {
        Stored s = lookup(id);
        return s == null ? java.util.Optional.empty() : java.util.Optional.of(s.workspaceId());
    }

    private Stored lookup(String id) {
        Stored cached = reportStorage.get(id);
        if (cached != null || repository == null) return cached;
        try {
            ReportVersionEntity entity = repository.findById(UUID.fromString(id)).orElse(null);
            if (entity == null) return null;
            Stored loaded = new Stored(entity.getWorkspaceId(), objectMapper.readValue(entity.getContentJson(), ReportSpecification.class));
            reportStorage.put(id, loaded);
            return loaded;
        } catch (IllegalArgumentException | com.fasterxml.jackson.core.JsonProcessingException e) {
            return null; // malformed id or unreadable stored content
        }
    }

    public String toHtml(ReportSpecification spec) { return toHtml(spec, false); }

    /** @param watermark adds a "Made with SheetReport" footer (free plan). */
    public String toHtml(ReportSpecification spec, boolean watermark) {
        // Branding values are user-supplied and land inside <style>, so only strictly validated values are used.
        var brand = spec.getBranding();
        String accent = brand != null && BrandingValidator.isValidColor(brand.getPrimaryColor()) ? brand.getPrimaryColor() : "#2a56e8";
        String font = brand != null && BrandingValidator.isValidFont(brand.getFontFamily()) ? brand.getFontFamily() : "Arial, sans-serif";
        String logo = brand != null && BrandingValidator.isValidLogo(brand.getLogoUrl()) ? brand.getLogoUrl() : null;
        StringBuilder html = new StringBuilder("<!doctype html><html><head><meta charset=\"utf-8\"><style>body{font-family:" + font + ";margin:0;color:#172033}h1{margin:0;font-size:26px}.rep-head{display:flex;justify-content:space-between;align-items:center;gap:24px;border-bottom:3px solid " + accent + ";padding-bottom:16px;margin-bottom:8px}.rep-head img{max-height:48px;max-width:180px;object-fit:contain}h2{font-size:16px;margin:0 0 12px}section{margin:20px 0;padding:16px;border:1px solid #d9e0ec;border-radius:8px}p{white-space:pre-wrap}.mark{text-align:center;color:#8a93a3;font-size:11px;margin-top:24px}.warn{color:#8a5a00;font-size:12px;margin:6px 0 0}.kpis{display:flex;gap:16px;flex-wrap:wrap}.kpi{padding:12px 16px;background:#f3f6fb;border-radius:6px}.kpi small{display:block;color:#5b6678}.kpi b{font-size:22px}section{break-inside:avoid}</style></head><body>");
        html.append("<div class=\"rep-head\"><h1>").append(escape(spec.getTitle())).append("</h1>");
        if (logo != null) html.append("<img alt=\"\" src=\"").append(logo).append("\">");
        html.append("</div>");
        if (spec.getSections() != null) {
            for (ReportSpecification.Section section : spec.getSections()) {
                html.append("<section><h2>").append(escape(section.getTitle())).append("</h2>");
                if (section.getMetrics() != null) {
                    html.append("<div class=\"kpis\">");
                    for (var m : section.getMetrics()) {
                        html.append("<div class=\"kpi\"><small>").append(escape(m.getName())).append("</small><b>")
                                .append(escape(MetricFormat.format(m.getValue(), m.getUnit())))
                                .append("</b></div>");
                    }
                    html.append("</div>");
                } else if (section.getSeries() != null) {
                    html.append(chartSvg(section));
                } else if (section.getText() != null) {
                    html.append("<p>").append(escape(section.getText())).append("</p>");
                }
                if (section.getWarnings() != null) {
                    for (String w : section.getWarnings()) html.append("<p class=\"warn\">").append(escape(w)).append("</p>");
                }
                html.append("</section>");
            }
        }
        if (watermark) html.append("<p class=\"mark\">Made with SheetReport &middot; Upgrade to remove this footer</p>");
        return html.append("</body></html>").toString();
    }

    static String formatNumber(java.math.BigDecimal v) {
        return v == null ? "" : new java.text.DecimalFormat("#,##0.##", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.US)).format(v);
    }

    private static final String[] COLORS = {"#257de0", "#f47230", "#00b894"};

    /** Server-side SVG so the PDF needs no scripts or network access. Bar chart for BAR, polyline for LINE. */
    String chartSvg(ReportSpecification.Section s) {
        int w = 640, h = 280, left = 60, bottom = 30, top = 10;
        java.util.List<String> labels = s.getLabels() == null ? java.util.List.of() : s.getLabels();
        double max = 0;
        for (var series : s.getSeries()) for (var v : series.getValues()) if (v != null) max = Math.max(max, v.doubleValue());
        if (max <= 0 || labels.isEmpty()) return "<p>No data to chart.</p>";
        int n = labels.size(), k = s.getSeries().size();
        double plotW = w - left - 10, plotH = h - top - bottom, slot = plotW / n;
        boolean line = "line".equalsIgnoreCase(s.getChartType());
        StringBuilder g = new StringBuilder("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + w + "\" height=\"" + h + "\" font-size=\"11\" font-family=\"Arial\">");
        g.append(String.format("<line x1=\"%d\" y1=\"%d\" x2=\"%d\" y2=\"%.1f\" stroke=\"#999\"/>", left, top, left, top + plotH));
        g.append(String.format("<text x=\"%d\" y=\"%d\" text-anchor=\"end\">%s</text>", left - 6, top + 10, escape(formatNumber(java.math.BigDecimal.valueOf(max)))));
        g.append(String.format("<text x=\"%d\" y=\"%.1f\" text-anchor=\"end\">0</text>", left - 6, top + plotH));
        for (int i = 0; i < n; i++) {
            g.append(String.format("<text x=\"%.1f\" y=\"%d\" text-anchor=\"middle\">%s</text>", left + slot * (i + .5), h - 10, escape(labels.get(i))));
        }
        for (int j = 0; j < k; j++) {
            var vals = s.getSeries().get(j).getValues();
            String color = COLORS[j % COLORS.length];
            StringBuilder pts = new StringBuilder();
            for (int i = 0; i < n && i < vals.size(); i++) {
                if (vals.get(i) == null) continue;
                double ph = vals.get(i).doubleValue() / max * plotH;
                if (line) {
                    pts.append(String.format("%.1f,%.1f ", left + slot * (i + .5), top + plotH - ph));
                } else {
                    double bw = slot * .8 / k;
                    g.append(String.format("<rect x=\"%.1f\" y=\"%.1f\" width=\"%.1f\" height=\"%.1f\" fill=\"%s\"/>", left + slot * (i + .1) + bw * j, top + plotH - ph, bw, ph, color));
                }
            }
            if (line) g.append("<polyline fill=\"none\" stroke=\"" + color + "\" stroke-width=\"2\" points=\"" + pts + "\"/>");
            g.append(String.format("<text x=\"%d\" y=\"%d\" fill=\"%s\">%s</text>", left + 10 + j * 140, top + 12, color, escape(s.getSeries().get(j).getName())));
        }
        return g.append("</svg>").toString();
    }

    private String escape(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
