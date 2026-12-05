package com.sheetreport.auth;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/**
 * The only place a request's workspace comes from: the signed token, never the URL or body.
 * A path that names someone else's workspace is answered with 404 so its existence isn't revealed.
 */
@Component
public class CurrentWorkspace {

    public UUID id() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a instanceof JwtAuthenticationToken t && t.getToken().getClaimAsString("ws") != null) {
            try { return UUID.fromString(t.getToken().getClaimAsString("ws")); }
            catch (IllegalArgumentException ignored) { /* fall through */ }
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in required.");
    }

    /** Use for routes shaped /workspaces/{id}/...: the id must be the caller's own. */
    public UUID require(UUID pathWorkspaceId) {
        UUID own = id();
        if (!own.equals(pathWorkspaceId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return own;
    }
}
