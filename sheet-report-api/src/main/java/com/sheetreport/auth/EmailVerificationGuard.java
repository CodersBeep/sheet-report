package com.sheetreport.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/** Creating reports and exports needs a verified email address, so reports and receipts go to a real inbox. */
@Component
public class EmailVerificationGuard {

    private final AuthService auth;
    private final boolean required;

    EmailVerificationGuard(AuthService auth, @Value("${app.auth.require-verified-email:true}") boolean required) {
        this.auth = auth;
        this.required = required;
    }

    public void requireVerified() {
        if (!required) return;
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (!(a instanceof JwtAuthenticationToken t)) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in required.");
        if (!auth.isVerified(UUID.fromString(t.getToken().getSubject()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Verify your email to create reports. Check your inbox, or resend the email from the banner.");
        }
    }
}
