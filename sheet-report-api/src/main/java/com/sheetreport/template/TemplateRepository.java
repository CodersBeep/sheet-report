package com.sheetreport.template;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface TemplateRepository extends JpaRepository<TemplateEntity, UUID> {
    List<TemplateEntity> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId);
}
