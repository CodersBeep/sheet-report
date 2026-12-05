package com.sheetreport.report;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface ReportVersionRepository extends JpaRepository<ReportVersionEntity, UUID> {}