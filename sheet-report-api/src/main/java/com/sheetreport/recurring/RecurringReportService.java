package com.sheetreport.recurring;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sheetreport.common.DataTable;
import com.sheetreport.report.ReportComposer;
import com.sheetreport.report.ReportService;
import com.sheetreport.report.ReportSpecification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Recurring reports: a report's setup saved once, rebuilt from each new file with the same layout,
 * and sent to the same recipients. Every method is scoped to the caller's workspace.
 */
@Service
public class RecurringReportService {

    static final int MAX_RECIPIENTS = 10;
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s,;<>]{1,64}@[^@\\s,;<>]+\\.[^@\\s,;<>]{2,}$");

    public record Summary(String id, String name, List<String> recipients, Integer reminderDay,
                          OffsetDateTime lastRunAt, int runs) { }

    public record HistoryItem(String id, String title, OffsetDateTime createdAt, String periodStart, String periodEnd,
                              DeliveryService.DeliveryView lastDelivery) { }

    public record Detail(String id, String name, List<String> recipients, Integer reminderDay,
                         List<String> requiredColumns, ReportSpecification layout, List<HistoryItem> history) { }

    private final RecurringReportRepository repository;
    private final ReportService reports;
    private final com.sheetreport.report.ReportVersionRepository versions;
    private final ReportComposer composer;
    private final DeliveryService deliveries;
    private final ObjectMapper mapper;

    public RecurringReportService(RecurringReportRepository repository, ReportService reports,
                                  com.sheetreport.report.ReportVersionRepository versions, ReportComposer composer,
                                  DeliveryService deliveries, ObjectMapper mapper) {
        this.repository = repository;
        this.reports = reports;
        this.versions = versions;
        this.composer = composer;
        this.deliveries = deliveries;
        this.mapper = mapper;
    }

    // ---------------------------------------------------------------- create / read / update / delete

    /** Saves the setup of an existing report as a recurring report; that report becomes its first run. */
    @Transactional
    public Detail create(UUID ws, String sourceReportId, String name, List<String> recipients, Integer reminderDay) {
        ReportSpecification source = sourceReportId == null ? null : reports.getReport(ws, sourceReportId);
        if (source == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found.");
        RecurringReportEntity e = new RecurringReportEntity();
        e.setId(UUID.randomUUID());
        e.setWorkspaceId(ws);
        e.setName(cleanName(name, source.getTitle()));
        e.setLayoutJson(write(layoutOf(source)));
        e.setRecipientsJson(write(cleanRecipients(recipients)));
        e.setReminderDay(cleanReminderDay(reminderDay));
        repository.save(e);
        reports.attachToRecurring(ws, sourceReportId, e.getId());
        return detail(ws, e.getId());
    }

    public List<Summary> list(UUID ws) {
        return repository.findByWorkspaceIdOrderByNameAsc(ws).stream().map(e -> {
            var runs = versions.findTop50ByWorkspaceIdAndRecurringReportIdOrderByCreatedAtDesc(ws, e.getId());
            return new Summary(e.getId().toString(), e.getName(), recipientsOf(e), toInt(e.getReminderDay()),
                    runs.isEmpty() ? null : runs.get(0).getCreatedAt(), runs.size());
        }).toList();
    }

    public Detail detail(UUID ws, UUID id) {
        RecurringReportEntity e = find(ws, id);
        ReportSpecification layout = layoutOf(e);
        List<HistoryItem> history = versions.findTop50ByWorkspaceIdAndRecurringReportIdOrderByCreatedAtDesc(ws, id).stream()
                .map(v -> {
                    ReportSpecification spec = reports.getReport(ws, v.getId().toString());
                    return new HistoryItem(v.getId().toString(), v.getTitle(), v.getCreatedAt(),
                            spec == null ? null : spec.getPeriodStart(), spec == null ? null : spec.getPeriodEnd(),
                            deliveries.latestFor(v.getId()).orElse(null));
                }).toList();
        return new Detail(e.getId().toString(), e.getName(), recipientsOf(e), toInt(e.getReminderDay()),
                List.copyOf(requiredColumns(layout)), layout, history);
    }

    /** The recurring report a saved report belongs to, if any. */
    public java.util.Optional<Summary> forReport(UUID ws, String reportId) {
        return reports.recurringIdOf(ws, reportId).flatMap(id -> repository.findByIdAndWorkspaceId(id, ws))
                .map(e -> new Summary(e.getId().toString(), e.getName(), recipientsOf(e), toInt(e.getReminderDay()), null, 0));
    }

    @Transactional
    public Detail update(UUID ws, UUID id, String name, List<String> recipients, Integer reminderDay) {
        RecurringReportEntity e = find(ws, id);
        e.setName(cleanName(name, e.getName()));
        e.setRecipientsJson(write(cleanRecipients(recipients)));
        Short day = cleanReminderDay(reminderDay);
        if (!java.util.Objects.equals(day, e.getReminderDay())) e.setLastRemindedOn(null);
        e.setReminderDay(day);
        e.setUpdatedAt(OffsetDateTime.now());
        repository.save(e);
        return detail(ws, id);
    }

    /** Deletes the setup. Reports already generated stay in history (unlinked). */
    @Transactional
    public void delete(UUID ws, UUID id) {
        repository.delete(find(ws, id));
    }

    // ---------------------------------------------------------------- run

    /**
     * Rebuilds the report from new rows with the saved layout. The caller checks verification and quota.
     * @return the new report's id
     */
    public String run(UUID ws, UUID id, List<Map<String, Object>> rows, com.sheetreport.branding.BrandingConfig branding) {
        RecurringReportEntity e = find(ws, id);
        ReportSpecification layout = layoutOf(e);
        if (rows == null || rows.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The new file has no data rows.");
        Set<String> headers = new LinkedHashSet<>();
        rows.forEach(r -> headers.addAll(r.keySet()));
        List<String> missing = requiredColumns(layout).stream().filter(c -> !headers.contains(c)).toList();
        if (!missing.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This report needs "
                    + (missing.size() == 1 ? "a column" : "columns") + " the new file doesn't have: "
                    + String.join(", ", missing.stream().map(c -> "\"" + c + "\"").toList())
                    + ". Rename the column in your file to match, or build a new report.");
        }
        ReportSpecification composed = composer.compose(layout, DataTable.builder().rows(rows).build());
        composed.setBranding(branding);
        return reports.createReport(ws, composed, id);
    }

    // ---------------------------------------------------------------- helpers

    /** The report's configuration with every computed value removed. */
    static ReportSpecification layoutOf(ReportSpecification spec) {
        List<ReportSpecification.Section> sections = new ArrayList<>();
        for (ReportSpecification.Section s : spec.getSections() == null ? List.<ReportSpecification.Section>of() : spec.getSections()) {
            sections.add(ReportSpecification.Section.builder()
                    .type(s.getType()).title(s.getTitle())
                    .dataPoints(s.getDataPoints() == null ? List.of() : List.copyOf(s.getDataPoints()))
                    .chartType(s.getChartType()).revenueColumn(s.getRevenueColumn()).costColumn(s.getCostColumn())
                    .aggregation(s.getAggregation()).compare(s.getCompare())
                    .groupBy(s.getGroupBy()).measures(s.getMeasures() == null ? null : List.copyOf(s.getMeasures()))
                    .topN(s.getTopN())
                    // Notes are the user's own words and carry over; a summary is recomputed each run.
                    .text("notes".equals(s.getType()) ? s.getText() : null)
                    .build());
        }
        return ReportSpecification.builder()
                .title(spec.getTitle()).theme(spec.getTheme()).currency(spec.getCurrency())
                .periodColumn(spec.getPeriodColumn()).granularity(spec.getGranularity())
                .sections(sections).build();
    }

    /** Every column the layout reads: a new file must have all of them. */
    static Set<String> requiredColumns(ReportSpecification layout) {
        Set<String> cols = new LinkedHashSet<>();
        addIfPresent(cols, layout.getPeriodColumn());
        for (ReportSpecification.Section s : layout.getSections()) {
            if ("summary".equals(s.getType()) || "notes".equals(s.getType())) continue;
            addIfPresent(cols, s.getRevenueColumn());
            addIfPresent(cols, s.getCostColumn());
            addIfPresent(cols, s.getGroupBy());
            if (s.getMeasures() != null) s.getMeasures().forEach(c -> addIfPresent(cols, c));
            // A KPI with a revenue column ignores dataPoints; otherwise dataPoints are column names.
            boolean usesDataPoints = !("kpi".equals(s.getType()) && s.getRevenueColumn() != null && !s.getRevenueColumn().isBlank())
                    && (s.getGroupBy() == null || s.getGroupBy().isBlank());
            if (usesDataPoints && s.getDataPoints() != null) s.getDataPoints().forEach(c -> addIfPresent(cols, c));
        }
        return cols;
    }

    private static void addIfPresent(Set<String> cols, String c) {
        if (c != null && !c.isBlank()) cols.add(c);
    }

    static List<String> cleanRecipients(List<String> recipients) {
        if (recipients == null) return List.of();
        Set<String> out = new LinkedHashSet<>();
        for (String r : recipients) {
            if (r == null || r.isBlank()) continue;
            String email = r.trim().toLowerCase(Locale.ROOT);
            if (email.length() > 254 || !EMAIL.matcher(email).matches()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "\"" + r.trim() + "\" is not a valid email address.");
            }
            out.add(email);
        }
        if (out.size() > MAX_RECIPIENTS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A report can go to at most " + MAX_RECIPIENTS + " people.");
        }
        return List.copyOf(out);
    }

    private static Short cleanReminderDay(Integer day) {
        if (day == null) return null;
        if (day < 1 || day > 28) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pick a reminder day from 1 to 28.");
        return day.shortValue();
    }

    private static String cleanName(String name, String fallback) {
        String n = name == null || name.isBlank() ? fallback : name.trim();
        if (n == null || n.isBlank()) n = "Monthly report";
        return n.length() > 255 ? n.substring(0, 255) : n;
    }

    private static Integer toInt(Short s) { return s == null ? null : s.intValue(); }

    RecurringReportEntity find(UUID ws, UUID id) {
        return repository.findByIdAndWorkspaceId(id, ws)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Monthly report not found."));
    }

    List<String> recipientsOf(RecurringReportEntity e) {
        try { return mapper.readValue(e.getRecipientsJson(), new TypeReference<List<String>>() { }); }
        catch (JsonProcessingException ex) { return List.of(); }
    }

    private ReportSpecification layoutOf(RecurringReportEntity e) {
        try { return mapper.readValue(e.getLayoutJson(), ReportSpecification.class); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("Unreadable recurring report layout", ex); }
    }

    private String write(Object value) {
        try { return mapper.writeValueAsString(value); }
        catch (JsonProcessingException ex) { throw new IllegalStateException(ex); }
    }
}
