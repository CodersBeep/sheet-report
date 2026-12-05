package com.sheetreport.report;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface ReportVersionRepository extends JpaRepository<ReportVersionEntity, UUID> {
    /** Reports that count against the plan: client reports of a split run are not counted. */
    long countByWorkspaceIdAndParentReportIdIsNullAndCreatedAtGreaterThanEqual(UUID workspaceId, java.time.OffsetDateTime since);

    List<ReportVersionEntity> findTop50ByWorkspaceIdAndParentReportIdIsNullOrderByCreatedAtDesc(UUID workspaceId);

    List<ReportVersionEntity> findTop50ByWorkspaceIdAndRecurringReportIdAndParentReportIdIsNullOrderByCreatedAtDesc(UUID workspaceId, UUID recurringReportId);

    List<ReportVersionEntity> findByWorkspaceIdAndParentReportIdOrderByClientNameAsc(UUID workspaceId, UUID parentReportId);
}
