package com.sheetreport.billing;

import com.sheetreport.auth.WorkspaceAccounts;
import com.sheetreport.report.ReportVersionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** Usage metering and limit enforcement. A "month" is the calendar month in UTC. */
@Service
public class PlanService {

    public record Usage(String plan, String planLabel, int used, int limit, boolean watermark, String resetsOn) { }

    private final WorkspaceAccounts accounts;
    private final ReportVersionRepository reports;

    public PlanService(WorkspaceAccounts accounts, ReportVersionRepository reports) {
        this.accounts = accounts;
        this.reports = reports;
    }

    public Usage usage(UUID workspaceId) {
        Plan plan = accounts.planOf(workspaceId);
        OffsetDateTime start = monthStart();
        int used = (int) reports.countByWorkspaceIdAndParentReportIdIsNullAndCreatedAtGreaterThanEqual(workspaceId, start);
        return new Usage(plan.name(), plan.label(), used, plan.reportsPerMonth(), plan.watermark(),
                start.plusMonths(1).toLocalDate().toString());
    }

    /** Throws 402 when the workspace has used its monthly reports. Call before creating a report. */
    public void requireQuota(UUID workspaceId) {
        Usage u = usage(workspaceId);
        if (u.used() >= u.limit()) {
            throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED,
                    "You've used all " + u.limit() + " reports on the " + u.planLabel() + " plan this month. Upgrade to create more.");
        }
    }

    /** Throws 402 unless the plan includes one report per client. */
    public void requireClientSplit(UUID workspaceId) {
        Plan plan = accounts.planOf(workspaceId);
        if (!plan.clientSplit()) {
            throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED,
                    "One report per client is part of the Business plan. Upgrade to split a file by client.");
        }
    }

    public boolean watermarked(UUID workspaceId) { return accounts.planOf(workspaceId).watermark(); }

    private static OffsetDateTime monthStart() {
        return OffsetDateTime.now(ZoneOffset.UTC).withDayOfMonth(1).toLocalDate().atStartOfDay().atOffset(ZoneOffset.UTC);
    }
}
