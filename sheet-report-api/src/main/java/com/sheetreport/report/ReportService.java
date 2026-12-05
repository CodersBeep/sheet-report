package com.sheetreport.report;

import org.springframework.stereotype.Service;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

@Service
public class ReportService {

    private final Map<String, ReportSpecification> reportStorage = new ConcurrentHashMap<>();
    private final ReportVersionRepository repository;
    private final ObjectMapper objectMapper;

    public ReportService() {
        this(null, new ObjectMapper());
    }

    public ReportService(ReportVersionRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    public String createReport(ReportSpecification spec) {
        String id = UUID.randomUUID().toString();
        reportStorage.put(id, spec);
        if (repository != null) {
            try {
                ReportVersionEntity entity = new ReportVersionEntity();
                entity.setId(UUID.fromString(id));
                entity.setContentJson(objectMapper.writeValueAsString(spec));
                repository.save(entity);
            } catch (Exception ignored) {
            }
        }
        return id;
    }

    public ReportSpecification getReport(String id) {
        ReportSpecification spec = reportStorage.get(id);
        if (spec == null && repository != null) {
            try {
                ReportVersionEntity entity = repository.findById(UUID.fromString(id)).orElse(null);
                if (entity != null && entity.getContentJson() != null) {
                    spec = objectMapper.readValue(entity.getContentJson(), ReportSpecification.class);
                    if (spec != null) reportStorage.put(id, spec);
                }
            } catch (Exception ignored) {
            }
        }
        return spec;
    }

    public String toHtml(ReportSpecification spec) {
        StringBuilder html = new StringBuilder("<!doctype html><html><head><meta charset=\"utf-8\"><style>body{font-family:Arial,sans-serif;margin:40px;color:#172033}h1{border-bottom:2px solid #344c76;padding-bottom:16px}section{margin:24px 0;padding:16px;border:1px solid #d9e0ec;border-radius:8px}p{white-space:pre-wrap}</style></head><body>");
        html.append("<h1>").append(escape(spec.getTitle())).append("</h1>");
        if (spec.getSections() != null) {
            for (ReportSpecification.Section section : spec.getSections()) {
                html.append("<section><h2>").append(escape(section.getTitle())).append("</h2><p>");
                if (section.getDataPoints() != null) {
                    html.append(escape(String.join(", ", section.getDataPoints())));
                }
                html.append("</p></section>");
            }
        }
        return html.append("</body></html>").toString();
    }

    private String escape(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
