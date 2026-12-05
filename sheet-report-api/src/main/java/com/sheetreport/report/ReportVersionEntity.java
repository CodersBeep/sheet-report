package com.sheetreport.report;

import jakarta.persistence.*;
import lombok.*;
import java.util.UUID;

@Entity
@Table(name = "report_versions")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ReportVersionEntity {
    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "content_json", columnDefinition = "jsonb")
    private String contentJson;
}