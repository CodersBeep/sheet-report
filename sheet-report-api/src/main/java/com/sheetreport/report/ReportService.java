package com.sheetreport.report;

import org.springframework.stereotype.Service;
import com.fasterxml.jackson.databind.ObjectMapper;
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
        return HtmlReportRenderer.render(spec, watermark);
    }

    static String formatNumber(java.math.BigDecimal v) { return HtmlReportRenderer.formatNumber(v); }
}
