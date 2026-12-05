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
    /** A split run builds at most this many client reports. */
    static final int MAX_CLIENTS = 100;
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s,;<>]{1,64}@[^@\\s,;<>]+\\.[^@\\s,;<>]{2,}$");

    /** @param clientName set when the report asked about is one client's report of a split run */
    public record Summary(String id, String name, List<String> recipients, Integer reminderDay,
                          OffsetDateTime lastRunAt, int runs, String clientName) { }

    /** One client's report in a split run, with that client's current recipients. */
    public record ClientRun(String reportId, String name, List<String> recipients,
                            DeliveryService.DeliveryView lastDelivery) { }

    public record HistoryItem(String id, String title, OffsetDateTime createdAt, String periodStart, String periodEnd,
                              DeliveryService.DeliveryView lastDelivery, List<ClientRun> clients) { }

    /** A client known from the saved recipients or the latest run. */
    public record Client(String name, List<String> recipients) { }

    public record Detail(String id, String name, List<String> recipients, Integer reminderDay,
                         List<String> requiredColumns, ReportSpecification layout, List<HistoryItem> history,
                         String splitColumn, List<Client> clients) { }

    /**
     * @param reportId the overall report (every row)
     * @param clients how many client reports were built
     * @param clientsWithoutRecipients clients built but not set up to receive their report yet
     * @param notes data notes about the split, e.g. rows with no client
     */
    public record RunResult(String reportId, int clients, List<String> clientsWithoutRecipients, List<String> notes) { }

    private final RecurringReportRepository repository;
    private final ReportService reports;
    private final com.sheetreport.report.ReportVersionRepository versions;
    private final ReportComposer composer;
    private final DeliveryService deliveries;
    private final ObjectMapper mapper;
    private final com.sheetreport.billing.PlanService plans;

    public RecurringReportService(RecurringReportRepository repository, ReportService reports,
                                  com.sheetreport.report.ReportVersionRepository versions, ReportComposer composer,
                                  DeliveryService deliveries, ObjectMapper mapper, com.sheetreport.billing.PlanService plans) {
        this.plans = plans;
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
        ReportSpecification layout = layoutOf(source);
        layout.setTitle(com.sheetreport.report.ReportTitle.withPlaceholder(layout.getTitle()));
        e.setLayoutJson(write(layout));
        e.setRecipientsJson(write(cleanRecipients(recipients)));
        e.setReminderDay(cleanReminderDay(reminderDay));
        repository.save(e);
        reports.attachToRecurring(ws, sourceReportId, e.getId());
        return detail(ws, e.getId());
    }

    public List<Summary> list(UUID ws) {
        return repository.findByWorkspaceIdOrderByNameAsc(ws).stream().map(e -> {
            var runs = versions.findTop50ByWorkspaceIdAndRecurringReportIdAndParentReportIdIsNullOrderByCreatedAtDesc(ws, e.getId());
            return new Summary(e.getId().toString(), e.getName(), recipientsOf(e), toInt(e.getReminderDay()),
                    runs.isEmpty() ? null : runs.get(0).getCreatedAt(), runs.size(), null);
        }).toList();
    }

    public Detail detail(UUID ws, UUID id) {
        RecurringReportEntity e = find(ws, id);
        ReportSpecification layout = layoutOf(e);
        Map<String, List<String>> byClient = clientRecipientsOf(e);
        List<HistoryItem> history = versions.findTop50ByWorkspaceIdAndRecurringReportIdAndParentReportIdIsNullOrderByCreatedAtDesc(ws, id).stream()
                .map(v -> {
                    ReportSpecification spec = reports.getReport(ws, v.getId().toString());
                    List<ClientRun> clients = reports.clientReportsOf(ws, v.getId()).stream()
                            .map(c -> new ClientRun(c.id(), c.clientName(), recipientsFor(byClient, c.clientName()),
                                    deliveries.latestFor(UUID.fromString(c.id())).orElse(null)))
                            .toList();
                    return new HistoryItem(v.getId().toString(), v.getTitle(), v.getCreatedAt(),
                            spec == null ? null : spec.getPeriodStart(), spec == null ? null : spec.getPeriodEnd(),
                            deliveries.latestFor(v.getId()).orElse(null), clients);
                }).toList();
        // Clients: everyone with saved recipients, plus everyone in the latest run (who may have none yet).
        Map<String, Client> clients = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        byClient.forEach((name, emails) -> clients.put(name, new Client(name, emails)));
        if (!history.isEmpty()) {
            history.get(0).clients().forEach(c -> clients.putIfAbsent(c.name(), new Client(c.name(), c.recipients())));
        }
        return new Detail(e.getId().toString(), e.getName(), recipientsOf(e), toInt(e.getReminderDay()),
                List.copyOf(requiredColumns(layout, e.getSplitColumn())), layout, history,
                e.getSplitColumn(), List.copyOf(clients.values()));
    }

    /**
     * The recurring report a saved report belongs to, if any. For one client's report of a split run the
     * recipients are that client's.
     */
    public java.util.Optional<Summary> forReport(UUID ws, String reportId) {
        String client = reports.clientOf(ws, reportId).orElse(null);
        return reports.recurringIdOf(ws, reportId).flatMap(id -> repository.findByIdAndWorkspaceId(id, ws))
                .map(e -> new Summary(e.getId().toString(), e.getName(),
                        client == null ? recipientsOf(e) : recipientsFor(clientRecipientsOf(e), client),
                        toInt(e.getReminderDay()), null, 0, client));
    }

    @Transactional
    public Detail update(UUID ws, UUID id, String name, List<String> recipients, Integer reminderDay) {
        return update(ws, id, name, recipients, reminderDay, null, null);
    }

    /**
     * @param splitColumn null keeps the current setting; blank stops splitting
     * @param clientRecipients null keeps the current recipients; otherwise replaces them all
     */
    @Transactional
    public Detail update(UUID ws, UUID id, String name, List<String> recipients, Integer reminderDay,
                         String splitColumn, Map<String, List<String>> clientRecipients) {
        RecurringReportEntity e = find(ws, id);
        if (splitColumn != null) {
            String column = splitColumn.isBlank() ? null : splitColumn.trim();
            if (column != null && column.length() > 255) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That column name is too long.");
            if (column != null && !column.equals(e.getSplitColumn())) plans.requireClientSplit(ws);
            e.setSplitColumn(column);
        }
        if (clientRecipients != null) e.setClientRecipientsJson(write(cleanClientRecipients(clientRecipients)));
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
     * Rebuilds the report from new rows with the saved layout. With a split column it also builds one report per
     * client, linked to the overall report; client reports don't count against the plan. The caller checks
     * verification and quota.
     */
    @Transactional
    public RunResult run(UUID ws, UUID id, List<Map<String, Object>> rows, com.sheetreport.branding.BrandingConfig branding) {
        RecurringReportEntity e = find(ws, id);
        ReportSpecification layout = layoutOf(e);
        String splitColumn = e.getSplitColumn();
        // A title written for the first report ("Invoices Jan-Aug 2026") follows each new period.
        String titleTemplate = com.sheetreport.report.ReportTitle.withPlaceholder(layout.getTitle());
        layout.setTitle(titleTemplate);
        if (splitColumn != null) plans.requireClientSplit(ws);
        if (rows == null || rows.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The new file has no data rows.");
        Set<String> headers = new LinkedHashSet<>();
        rows.forEach(r -> headers.addAll(r.keySet()));
        List<String> missing = requiredColumns(layout, splitColumn).stream().filter(c -> !headers.contains(c)).toList();
        if (!missing.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This report needs "
                    + (missing.size() == 1 ? "a column" : "columns") + " the new file doesn't have: "
                    + String.join(", ", missing.stream().map(c -> "\"" + c + "\"").toList())
                    + ". Rename the column in your file to match, or build a new report.");
        }
        Map<String, List<Map<String, Object>>> byClient = splitColumn == null ? Map.of() : splitRows(rows, splitColumn);
        if (byClient.size() > MAX_CLIENTS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "\"" + splitColumn + "\" has " + byClient.size()
                    + " different values in this file. A file can be split into at most " + MAX_CLIENTS
                    + " client reports. Check that this is the client column.");
        }
        ReportSpecification composed = composer.compose(layout, DataTable.builder().rows(rows).build());
        composed.setBranding(branding);
        String overallId = reports.createReport(ws, composed, id);
        if (splitColumn == null) return new RunResult(overallId, 0, List.of(), List.of());

        Map<String, List<String>> recipients = clientRecipientsOf(e);
        List<String> withoutRecipients = new ArrayList<>();
        for (var client : byClient.entrySet()) {
            ReportSpecification fresh = layoutOf(e);
            fresh.setTitle(titleTemplate);
            ReportSpecification clientReport = composer.compose(clientLayout(fresh, splitColumn, client.getKey()),
                    DataTable.builder().rows(client.getValue()).build());
            clientReport.setBranding(branding);
            reports.createReport(ws, clientReport, id, UUID.fromString(overallId), client.getKey());
            if (recipientsFor(recipients, client.getKey()).isEmpty()) withoutRecipients.add(client.getKey());
        }
        List<String> notes = new ArrayList<>();
        long blank = rows.stream().filter(r -> clientOf(r, splitColumn) == null).count();
        if (blank > 0) {
            notes.add(blank + (blank == 1 ? " row has" : " rows have") + " no value in \"" + splitColumn
                    + "\". They are in the overall report but in no client's report.");
        }
        if (byClient.isEmpty()) notes.add("No row has a value in \"" + splitColumn + "\", so no client reports were built.");
        return new RunResult(overallId, byClient.size(), List.copyOf(withoutRecipients), List.copyOf(notes));
    }

    /** Rows grouped by client, sorted by client name. Client names are trimmed; case differences are the same client. */
    static Map<String, List<Map<String, Object>>> splitRows(List<Map<String, Object>> rows, String column) {
        Map<String, List<Map<String, Object>>> out = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Map<String, Object> r : rows) {
            String client = clientOf(r, column);
            if (client != null) out.computeIfAbsent(client, k -> new ArrayList<>()).add(r);
        }
        return out;
    }

    private static String clientOf(Map<String, Object> row, String column) {
        Object v = row.get(column);
        String s = v == null ? "" : v.toString().strip();
        if (s.isEmpty()) return null;
        return s.length() > 255 ? s.substring(0, 255) : s;
    }

    /**
     * One client's layout: the title names the client, and sections grouped by the client column are dropped
     * (a chart of one client by client is a single bar).
     */
    static ReportSpecification clientLayout(ReportSpecification layout, String splitColumn, String client) {
        String base = layout.getTitle() == null || layout.getTitle().isBlank() ? "Report" : layout.getTitle();
        layout.setTitle(base + " – " + client);
        List<ReportSpecification.Section> kept = layout.getSections().stream()
                .filter(s -> s.getGroupBy() == null || !s.getGroupBy().equalsIgnoreCase(splitColumn)).toList();
        layout.setSections(new ArrayList<>(kept));
        return layout;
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

    /** Every column the layout reads, plus the split column: a new file must have all of them. */
    static Set<String> requiredColumns(ReportSpecification layout, String splitColumn) {
        Set<String> cols = requiredColumns(layout);
        addIfPresent(cols, splitColumn);
        return cols;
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

    static Map<String, List<String>> cleanClientRecipients(Map<String, List<String>> byClient) {
        Map<String, List<String>> out = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (var entry : byClient.entrySet()) {
            String client = entry.getKey() == null ? "" : entry.getKey().strip();
            if (client.isEmpty() || client.length() > 255) continue;
            List<String> emails;
            try {
                emails = cleanRecipients(entry.getValue());
            } catch (ResponseStatusException ex) {
                throw new ResponseStatusException(ex.getStatusCode(), client + ": " + ex.getReason());
            }
            if (!emails.isEmpty()) out.put(client, emails);
        }
        if (out.size() > MAX_CLIENTS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You can set up at most " + MAX_CLIENTS + " clients.");
        }
        return new java.util.LinkedHashMap<>(out);
    }

    /** A client's recipients; client names match regardless of case and surrounding spaces. */
    static List<String> recipientsFor(Map<String, List<String>> byClient, String client) {
        if (client == null) return List.of();
        String key = client.strip();
        for (var entry : byClient.entrySet()) {
            if (entry.getKey().strip().equalsIgnoreCase(key)) return entry.getValue();
        }
        return List.of();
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

    Map<String, List<String>> clientRecipientsOf(RecurringReportEntity e) {
        try { return mapper.readValue(e.getClientRecipientsJson(), new TypeReference<java.util.LinkedHashMap<String, List<String>>>() { }); }
        catch (JsonProcessingException | IllegalArgumentException ex) { return Map.of(); }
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
