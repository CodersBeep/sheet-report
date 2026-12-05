package com.sheetreport.recurring;

import com.sheetreport.mail.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/** Once a day, emails owners whose recurring reports are due a new upload today. */
@Component
@ConditionalOnProperty(name = "app.reminders.enabled", havingValue = "true", matchIfMissing = true)
public class ReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReminderScheduler.class);

    private final RecurringReportRepository repository;
    private final WorkspaceOwners owners;
    private final EmailSender email;
    private final String publicUrl;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public ReminderScheduler(RecurringReportRepository repository, WorkspaceOwners owners, EmailSender email,
                             @Value("${app.public-url:http://localhost:4200}") String publicUrl) {
        this(repository, owners, email, publicUrl, Clock.systemDefaultZone());
    }

    ReminderScheduler(RecurringReportRepository repository, WorkspaceOwners owners, EmailSender email,
                      String publicUrl, Clock clock) {
        this.repository = repository;
        this.owners = owners;
        this.email = email;
        this.publicUrl = publicUrl.replaceAll("/+$", "");
        this.clock = clock;
    }

    /** Runs hourly so a restart or a missed run still sends today's reminders, once. */
    @Scheduled(cron = "${app.reminders.cron:0 0 * * * *}")
    public void sendDue() {
        LocalDate today = LocalDate.now(clock);
        if (today.getDayOfMonth() > 28) return;
        for (RecurringReportEntity r : repository.findByReminderDay((short) today.getDayOfMonth())) {
            if (today.equals(r.getLastRemindedOn())) continue;
            owners.of(r.getWorkspaceId()).ifPresent(owner -> {
                try {
                    email.send(owner.email(), "Time to update " + r.getName(), body(r, owner));
                } catch (RuntimeException e) {
                    log.warn("Reminder for recurring report {} failed: {}", r.getId(), e.getClass().getSimpleName());
                }
            });
            r.setLastRemindedOn(today);
            repository.save(r);
        }
    }

    private String body(RecurringReportEntity r, WorkspaceOwners.Owner owner) {
        String hi = owner.name() == null || owner.name().isBlank() ? "Hi" : "Hi " + owner.name();
        return hi + ",\n\nIt's time for this month's " + r.getName() + ". Upload the new file and SheetReport rebuilds "
                + "the report with the same layout, ready to send:\n\n" + publicUrl + "/recurring/" + r.getId()
                + "\n\nYou get this reminder on day " + r.getReminderDay() + " of each month. Change or turn it off on the "
                + "same page.\n\nSheetReport";
    }
}
