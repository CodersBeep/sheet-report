package com.sheetreport.recurring;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sheetreport.auth.ActionLimiter;
import com.sheetreport.export.ExportService;
import com.sheetreport.mail.EmailSender;
import com.sheetreport.report.ReportService;
import com.sheetreport.report.ReportSpecification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * "Send to client": records a delivery, has the export worker render the PDF, then emails it to each recipient
 * with replies going to the workspace owner.
 */
@Service
public class DeliveryService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryService.class);
    static final int SENDS_PER_HOUR = 20;
    /** "Send to all clients" counts as one batch; a batch can hold up to MAX_CLIENTS sends. */
    static final int CLIENT_BATCHES_PER_HOUR = 5;
    static final int MESSAGE_LIMIT = 2000;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US);

    public record DeliveryView(String id, String status, List<String> recipients, OffsetDateTime createdAt,
                               OffsetDateTime sentAt, String errorMessage) { }

    public record ClientDelivery(String clientName, String reportId, DeliveryView delivery) { }

    /** @param skipped clients with no recipients set up, who were not sent anything */
    public record ClientSendResult(List<ClientDelivery> sent, List<String> skipped) { }

    private final ReportDeliveryRepository repository;
    private final RecurringReportRepository recurring;
    private final ReportService reports;
    private final ExportService exports;
    private final EmailSender email;
    private final WorkspaceOwners owners;
    private final ActionLimiter limiter;
    private final ObjectMapper mapper;

    public DeliveryService(ReportDeliveryRepository repository, RecurringReportRepository recurring, ReportService reports,
                           ExportService exports, EmailSender email, WorkspaceOwners owners, ActionLimiter limiter,
                           ObjectMapper mapper) {
        this.repository = repository;
        this.recurring = recurring;
        this.reports = reports;
        this.exports = exports;
        this.email = email;
        this.owners = owners;
        this.limiter = limiter;
        this.mapper = mapper;
    }

    /**
     * Queues a send. Recipients default to the report's recurring-report recipients. The caller checks verification.
     */
    public DeliveryView request(UUID ws, String reportId, List<String> recipients, String message) {
        if (reports.getReport(ws, reportId) == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found.");
        List<String> to = recipients == null || recipients.isEmpty()
                ? defaultRecipients(ws, reportId)
                : RecurringReportService.cleanRecipients(recipients);
        if (to.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add at least one email address to send the report to.");
        String note = cleanMessage(message);
        if (!limiter.tryAcquire("deliver:" + ws, SENDS_PER_HOUR, Duration.ofHours(1))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "You've sent a lot of reports in the last hour. Try again later.");
        }
        return view(queue(ws, reportId, to, note));
    }

    /**
     * Sends every client report of a split run to its client's recipients. Clients without recipients are skipped
     * and named in the result. The caller checks verification.
     */
    public ClientSendResult requestForClients(UUID ws, String overallReportId, String message) {
        if (reports.getReport(ws, overallReportId) == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found.");
        var clients = reports.clientReportsOf(ws, UUID.fromString(overallReportId));
        if (clients.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This report has no client reports to send.");
        var setup = reports.recurringIdOf(ws, overallReportId).flatMap(id -> recurring.findByIdAndWorkspaceId(id, ws));
        var byClient = setup.map(this::clientRecipientsOf).orElse(java.util.Map.of());
        String note = cleanMessage(message);
        List<String> skipped = new ArrayList<>();
        List<ClientDelivery> toSend = new ArrayList<>();
        for (var c : clients) {
            if (RecurringReportService.recipientsFor(byClient, c.clientName()).isEmpty()) skipped.add(c.clientName());
            else toSend.add(new ClientDelivery(c.clientName(), c.id(), null));
        }
        if (toSend.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "None of these clients has an email address yet. Add them in the clients list first.");
        }
        if (!limiter.tryAcquire("deliver-clients:" + ws, CLIENT_BATCHES_PER_HOUR, Duration.ofHours(1))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "You've sent to all clients several times in the last hour. Try again later.");
        }
        List<ClientDelivery> sent = toSend.stream().map(c -> new ClientDelivery(c.clientName(), c.reportId(),
                view(queue(ws, c.reportId(), RecurringReportService.recipientsFor(byClient, c.clientName()), note)))).toList();
        return new ClientSendResult(sent, List.copyOf(skipped));
    }

    /** A client report goes to its client's recipients; any other report to the monthly report's recipients. */
    private List<String> defaultRecipients(UUID ws, String reportId) {
        var setup = reports.recurringIdOf(ws, reportId).flatMap(id -> recurring.findByIdAndWorkspaceId(id, ws));
        if (setup.isEmpty()) return List.of();
        String client = reports.clientOf(ws, reportId).orElse(null);
        return client == null ? recipientsOf(setup.get())
                : RecurringReportService.recipientsFor(clientRecipientsOf(setup.get()), client);
    }

    private static String cleanMessage(String message) {
        String note = message == null || message.isBlank() ? null : message.strip();
        if (note != null && note.length() > MESSAGE_LIMIT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Keep the message under " + MESSAGE_LIMIT + " characters.");
        }
        return note;
    }

    private ReportDeliveryEntity queue(UUID ws, String reportId, List<String> to, String note) {
        ReportDeliveryEntity d = new ReportDeliveryEntity();
        d.setId(UUID.randomUUID());
        d.setWorkspaceId(ws);
        d.setSavedReportId(UUID.fromString(reportId));
        d.setRecipientsJson(write(to));
        d.setMessage(note);
        repository.save(d);
        d.setExportId(exports.triggerExport(d.getSavedReportId(), ws, d.getId()).getId());
        repository.save(d);
        return d;
    }

    public List<DeliveryView> list(UUID ws, String reportId) {
        try {
            return repository.findTop20ByWorkspaceIdAndSavedReportIdOrderByCreatedAtDesc(ws, UUID.fromString(reportId))
                    .stream().map(this::view).toList();
        } catch (IllegalArgumentException e) {
            return List.of();
        }
    }

    Optional<DeliveryView> latestFor(UUID reportId) {
        return repository.findFirstBySavedReportIdOrderByCreatedAtDesc(reportId).map(this::view);
    }

    /** Called by the export worker once the PDF exists. Never throws: failures are recorded on the delivery. */
    public void deliver(UUID deliveryId, Path pdf) {
        ReportDeliveryEntity d = repository.findById(deliveryId).orElse(null);
        if (d == null || !ReportDeliveryEntity.PENDING.equals(d.getStatus())) return;
        try {
            ReportSpecification spec = reports.getReportUnscoped(d.getSavedReportId().toString());
            String title = spec == null || spec.getTitle() == null || spec.getTitle().isBlank() ? "Report" : spec.getTitle();
            var owner = owners.of(d.getWorkspaceId()).orElse(null);
            byte[] bytes = Files.readAllBytes(pdf);
            var attachment = new EmailSender.Attachment(fileName(title), "application/pdf", bytes);
            String body = body(d.getMessage(), title, spec, owner);
            List<String> failed = new ArrayList<>();
            for (String to : recipientsOf(d)) {
                try {
                    email.send(to, owner == null ? null : owner.email(), title, body, attachment);
                } catch (RuntimeException e) {
                    log.warn("Report delivery {} to one recipient failed: {}", d.getId(), e.getClass().getSimpleName());
                    failed.add(to);
                }
            }
            if (failed.isEmpty()) {
                d.setStatus(ReportDeliveryEntity.SENT);
                d.setSentAt(OffsetDateTime.now());
                d.setErrorMessage(null);
            } else {
                d.setStatus(ReportDeliveryEntity.FAILED);
                d.setErrorMessage("Could not send to " + String.join(", ", failed) + ".");
                if (failed.size() < recipientsOf(d).size()) d.setSentAt(OffsetDateTime.now());
            }
        } catch (IOException | RuntimeException e) {
            log.error("Report delivery {} failed", d.getId(), e);
            d.setStatus(ReportDeliveryEntity.FAILED);
            d.setErrorMessage("The email could not be sent.");
        }
        repository.save(d);
    }

    /** Called by the export worker when the PDF could not be made. */
    public void failed(UUID deliveryId, String reason) {
        repository.findById(deliveryId).filter(d -> ReportDeliveryEntity.PENDING.equals(d.getStatus())).ifPresent(d -> {
            d.setStatus(ReportDeliveryEntity.FAILED);
            d.setErrorMessage("The PDF could not be generated: " + reason);
            repository.save(d);
        });
    }

    static String body(String message, String title, ReportSpecification spec, WorkspaceOwners.Owner owner) {
        StringBuilder sb = new StringBuilder();
        if (message != null && !message.isBlank()) sb.append(message.strip()).append("\n\n");
        sb.append("Attached: ").append(title);
        String period = period(spec);
        if (!period.isEmpty()) sb.append(", covering ").append(period);
        sb.append(".\n\n");
        if (owner != null) {
            sb.append("Sent by ").append(owner.name() == null || owner.name().isBlank() ? owner.email() : owner.name())
                    .append(". Reply to this email to reach them.\n\n");
        }
        sb.append("Made with SheetReport");
        return sb.toString();
    }

    private static String period(ReportSpecification spec) {
        if (spec == null || spec.getPeriodStart() == null || spec.getPeriodEnd() == null) return "";
        try {
            return DATE.format(LocalDate.parse(spec.getPeriodStart())) + " to " + DATE.format(LocalDate.parse(spec.getPeriodEnd()));
        } catch (RuntimeException e) {
            return "";
        }
    }

    static String fileName(String title) {
        String safe = title.replaceAll("[^\\w\\- ]+", "").trim();
        return (safe.isEmpty() ? "report" : safe) + ".pdf";
    }

    private DeliveryView view(ReportDeliveryEntity d) {
        return new DeliveryView(d.getId().toString(), d.getStatus(), recipientsOf(d), d.getCreatedAt(), d.getSentAt(), d.getErrorMessage());
    }

    private List<String> recipientsOf(ReportDeliveryEntity d) { return read(d.getRecipientsJson()); }

    private List<String> recipientsOf(RecurringReportEntity e) { return read(e.getRecipientsJson()); }

    private java.util.Map<String, List<String>> clientRecipientsOf(RecurringReportEntity e) {
        try { return mapper.readValue(e.getClientRecipientsJson(), new TypeReference<java.util.LinkedHashMap<String, List<String>>>() { }); }
        catch (JsonProcessingException | IllegalArgumentException ex) { return java.util.Map.of(); }
    }

    private List<String> read(String json) {
        try { return mapper.readValue(json, new TypeReference<List<String>>() { }); }
        catch (JsonProcessingException e) { return List.of(); }
    }

    private String write(Object value) {
        try { return mapper.writeValueAsString(value); }
        catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
}
