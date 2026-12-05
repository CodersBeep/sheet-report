package com.sheetreport.recurring;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.UUID;

/** One "send to client": the report's PDF emailed to a list of recipients. */
@Entity
@Table(name = "report_deliveries")
@Getter @Setter @NoArgsConstructor
public class ReportDeliveryEntity {
    public static final String PENDING = "PENDING";
    public static final String SENT = "SENT";
    public static final String FAILED = "FAILED";

    @Id
    private UUID id;

    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    @Column(name = "saved_report_id", nullable = false)
    private UUID savedReportId;

    @Column(name = "export_id")
    private UUID exportId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "recipients_json", nullable = false)
    private String recipientsJson;

    @Column(columnDefinition = "TEXT")
    private String message;

    @Column(nullable = false, length = 20)
    private String status = PENDING;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();

    @Column(name = "sent_at")
    private OffsetDateTime sentAt;
}
