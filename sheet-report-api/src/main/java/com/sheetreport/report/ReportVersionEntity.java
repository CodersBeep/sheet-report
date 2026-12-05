package com.sheetreport.report;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "saved_reports")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ReportVersionEntity {
    @Id
    private UUID id;

    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    @Column(nullable = false)
    private String title;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "content_json", nullable = false)
    private String contentJson;

    /** The recurring report this was generated for, if any. */
    @Column(name = "recurring_report_id")
    private UUID recurringReportId;

    /** For a client report: the overall report of the same run. Client reports don't count against the plan. */
    @Column(name = "parent_report_id")
    private UUID parentReportId;

    /** For a client report: the value of the split column this report covers. */
    @Column(name = "client_name")
    private String clientName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();
}
