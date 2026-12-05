package com.sheetreport.recurring;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** A report's saved setup that is rebuilt from each month's new file and sent to the same people. */
@Entity
@Table(name = "recurring_reports")
@Getter @Setter @NoArgsConstructor
public class RecurringReportEntity {
    @Id
    private UUID id;

    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    @Column(nullable = false)
    private String name;

    /** A ReportSpecification with configuration only (no computed numbers). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "layout_json", nullable = false)
    private String layoutJson;

    /** JSON array of email addresses. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "recipients_json", nullable = false)
    private String recipientsJson = "[]";

    /** When set, each upload also builds one report per value of this column (one per client). */
    @Column(name = "split_column")
    private String splitColumn;

    /** JSON object: client value -> array of email addresses. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "client_recipients_json", nullable = false)
    private String clientRecipientsJson = "{}";

    /** Day of the month (1-28) to remind the owner to upload new data; null for no reminder. */
    @Column(name = "reminder_day")
    private Short reminderDay;

    @Column(name = "last_reminded_on")
    private LocalDate lastRemindedOn;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now();
}
