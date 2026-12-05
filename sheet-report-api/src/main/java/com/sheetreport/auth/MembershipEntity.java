package com.sheetreport.auth;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "workspace_members")
@IdClass(MembershipEntity.Key.class)
@Getter @Setter @NoArgsConstructor
public class MembershipEntity {

    public static class Key implements Serializable {
        public UUID workspaceId;
        public UUID userId;
        @Override public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(workspaceId, k.workspaceId) && Objects.equals(userId, k.userId);
        }
        @Override public int hashCode() { return Objects.hash(workspaceId, userId); }
    }

    @Id @Column(name = "workspace_id")
    private UUID workspaceId;
    @Id @Column(name = "user_id")
    private UUID userId;
    @Column(nullable = false)
    private String role;
}
