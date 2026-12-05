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
        return createReport(workspaceId, spec, null);
    }

    /** @param recurringReportId the recurring report this run belongs to, or null. */
    public String createReport(UUID workspaceId, ReportSpecification spec, UUID recurringReportId) {
        return createReport(workspaceId, spec, recurringReportId, null, null);
    }

    /**
     * @param parentReportId for a client report, the run's overall report; null otherwise
     * @param clientName for a client report, the split column's value it covers
     */
    public String createReport(UUID workspaceId, ReportSpecification spec, UUID recurringReportId,
                               UUID parentReportId, String clientName) {
        UUID id = UUID.randomUUID();
        if (repository != null) {
            try {
                ReportVersionEntity entity = new ReportVersionEntity();
                entity.setId(id);
                entity.setWorkspaceId(workspaceId);
                entity.setTitle(spec.getTitle() == null || spec.getTitle().isBlank() ? "Untitled report" : spec.getTitle());
                entity.setContentJson(objectMapper.writeValueAsString(spec));
                entity.setRecurringReportId(recurringReportId);
                entity.setParentReportId(parentReportId);
                entity.setClientName(clientName);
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
        return repository.findTop50ByWorkspaceIdAndParentReportIdIsNullOrderByCreatedAtDesc(workspaceId).stream()
                .map(e -> new ReportSummary(e.getId().toString(), e.getTitle(), e.getCreatedAt())).toList();
    }

    /** The recurring report a saved report belongs to, if any. */
    public java.util.Optional<UUID> recurringIdOf(UUID workspaceId, String id) {
        return entity(workspaceId, id).map(ReportVersionEntity::getRecurringReportId);
    }

    /** For a client report of a split run, the client it covers. */
    public java.util.Optional<String> clientOf(UUID workspaceId, String id) {
        return entity(workspaceId, id).map(ReportVersionEntity::getClientName);
    }

    public record ClientReport(String id, String clientName) { }

    /** The client reports built in the same run as the given overall report, by client name. */
    public java.util.List<ClientReport> clientReportsOf(UUID workspaceId, UUID parentReportId) {
        if (repository == null) return java.util.List.of();
        return repository.findByWorkspaceIdAndParentReportIdOrderByClientNameAsc(workspaceId, parentReportId).stream()
                .map(e -> new ClientReport(e.getId().toString(), e.getClientName())).toList();
    }

    private java.util.Optional<ReportVersionEntity> entity(UUID workspaceId, String id) {
        if (repository == null || id == null) return java.util.Optional.empty();
        try {
            return repository.findById(UUID.fromString(id)).filter(e -> e.getWorkspaceId().equals(workspaceId));
        } catch (IllegalArgumentException e) {
            return java.util.Optional.empty();
        }
    }

    /** Links an existing report to a recurring report (the report it was made from). */
    public void attachToRecurring(UUID workspaceId, String id, UUID recurringReportId) {
        if (repository == null) return;
        repository.findById(UUID.fromString(id)).filter(e -> e.getWorkspaceId().equals(workspaceId)).ifPresent(e -> {
            e.setRecurringReportId(recurringReportId);
            repository.save(e);
        });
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
