package com.sheetreport.report;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface ReportVersionRepository extends JpaRepository<ReportVersionEntity, UUID> {
    long countByWorkspaceIdAndCreatedAtGreaterThanEqual(UUID workspaceId, java.time.OffsetDateTime since);

    List<ReportVersionEntity> findTop50ByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId);

    List<ReportVersionEntity> findTop50ByWorkspaceIdAndRecurringReportIdOrderByCreatedAtDesc(UUID workspaceId, UUID recurringReportId);
}
