package com.sheetreport.export;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface ExportRepository extends JpaRepository<Export, UUID> {}