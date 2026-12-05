package com.sheetreport.recurring;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/** The owner of a workspace: who reminders go to, and where clients' replies go. */
@Component
class WorkspaceOwners {

    record Owner(String email, String name) { }

    private final JdbcTemplate jdbc;

    WorkspaceOwners(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    Optional<Owner> of(UUID workspaceId) {
        return jdbc.query("SELECT u.email, u.name FROM workspaces w JOIN users u ON u.id = w.owner_id WHERE w.id = ?",
                (rs, i) -> new Owner(rs.getString(1), rs.getString(2)), workspaceId).stream().findFirst();
    }
}
