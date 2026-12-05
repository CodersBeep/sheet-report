package com.sheetreport.branding;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.UUID;

@Entity
@Table(name = "workspace_branding")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class BrandingEntity {
    @Id
    @Column(name = "workspace_id")
    private UUID workspaceId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "config_json", nullable = false)
    private String configJson;
}
