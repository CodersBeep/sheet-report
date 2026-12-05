package com.sheetreport.recurring;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface RecurringReportRepository extends JpaRepository<RecurringReportEntity, UUID> {
    List<RecurringReportEntity> findByWorkspaceIdOrderByNameAsc(UUID workspaceId);
    Optional<RecurringReportEntity> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
    List<RecurringReportEntity> findByReminderDay(Short reminderDay);
}

interface ReportDeliveryRepository extends JpaRepository<ReportDeliveryEntity, UUID> {
    List<ReportDeliveryEntity> findTop20ByWorkspaceIdAndSavedReportIdOrderByCreatedAtDesc(UUID workspaceId, UUID savedReportId);
    Optional<ReportDeliveryEntity> findFirstBySavedReportIdOrderByCreatedAtDesc(UUID savedReportId);
}
