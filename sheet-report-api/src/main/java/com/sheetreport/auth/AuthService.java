package com.sheetreport.auth;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class AuthService {

    public record Session(String token, UUID userId, String email, String name, UUID workspaceId, boolean emailVerified) { }

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]+\\.[^@\\s]{2,}$");
    private static final Duration TOKEN_TTL = Duration.ofHours(12);
    // A real BCrypt hash of a random string: checked when the email is unknown so response time doesn't reveal it.
    private final String dummyHash;

    private final UserRepository users;
    private final WorkspaceRepository workspaces;
    private final MembershipRepository memberships;
    private final PasswordEncoder encoder;
    private final JwtEncoder jwt;
    private final LoginRateLimiter limiter;
    private final AuthTokens tokens;
    private final com.sheetreport.mail.MailService mail;
    private final ActionLimiter actions;

    AuthService(UserRepository users, WorkspaceRepository workspaces, MembershipRepository memberships,
                PasswordEncoder encoder, JwtEncoder jwt, LoginRateLimiter limiter,
                AuthTokens tokens, com.sheetreport.mail.MailService mail, ActionLimiter actions) {
        this.users = users; this.workspaces = workspaces; this.memberships = memberships;
        this.encoder = encoder; this.jwt = jwt; this.limiter = limiter;
        this.tokens = tokens; this.mail = mail; this.actions = actions;
        this.dummyHash = encoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public Session register(String email, String name, String password) {
        String e = normalise(email);
        if (e == null || e.length() > 254 || !EMAIL.matcher(e).matches()) throw bad("Enter a valid email address.");
        checkPassword(password);
        String display = name == null || name.isBlank() ? e.substring(0, e.indexOf('@')) : name.trim();
        if (display.length() > 100) throw bad("The name is too long.");
        if (users.existsByEmail(e)) throw conflict();

        try {
            UserEntity u = new UserEntity();
            u.setId(UUID.randomUUID());
            u.setEmail(e);
            u.setName(display);
            u.setPasswordHash(encoder.encode(password));
            users.saveAndFlush(u);

            WorkspaceEntity w = new WorkspaceEntity();
            w.setId(UUID.randomUUID());
            w.setOwnerId(u.getId());
            w.setName(display + "'s workspace");
            workspaces.saveAndFlush(w);

            MembershipEntity m = new MembershipEntity();
            m.setWorkspaceId(w.getId());
            m.setUserId(u.getId());
            m.setRole("OWNER");
            memberships.save(m);
            return session(u, w.getId());
        } catch (DataIntegrityViolationException race) {
            throw conflict(); // two sign-ups with the same email at once
        }
    }

    public Session login(String email, String password) {
        String e = normalise(email);
        String key = e == null ? "" : e;
        if (limiter.isBlocked(key)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many failed attempts. Try again in 15 minutes.");
        }
        UserEntity u = e == null ? null : users.findByEmail(e).orElse(null);
        String hash = u != null && u.getPasswordHash() != null ? u.getPasswordHash() : dummyHash;
        boolean ok = password != null && encoder.matches(password, hash) && u != null && u.getPasswordHash() != null;
        if (!ok) {
            limiter.recordFailure(key);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password.");
        }
        limiter.reset(key);
        UUID ws = memberships.findByUserId(u.getId()).stream().findFirst().map(MembershipEntity::getWorkspaceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "This account has no workspace."));
        return session(u, ws);
    }

    private static void checkPassword(String password) {
        if (password == null || password.length() < 10) throw bad("Use a password of at least 10 characters.");
        if (password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) throw bad("The password is too long (72 bytes at most).");
    }

    // ---- email verification ------------------------------------------------------------------------------

    /** Emails a fresh verification link. Called after the account exists, outside the sign-up transaction. */
    public void sendVerificationEmail(UUID userId) {
        users.findById(userId).filter(u -> u.getEmailVerifiedAt() == null).ifPresent(u ->
                mail.sendVerification(u.getEmail(), u.getName(), tokens.issue(u.getId(), AuthTokens.VERIFY_EMAIL, Duration.ofHours(24))));
    }

    /** For the "resend" button: limited so it can't be used to spam an inbox. */
    public void resendVerification(UUID userId) {
        if (!actions.tryAcquire("verify:" + userId, 3, Duration.ofMinutes(15))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Please wait a few minutes before requesting another email.");
        }
        sendVerificationEmail(userId);
    }

    @Transactional
    public void verifyEmail(String token) {
        AuthTokenEntity t = tokens.find(token, AuthTokens.VERIFY_EMAIL)
                .orElseThrow(() -> bad("This link is invalid or has expired. Request a new one from your account."));
        users.findById(t.getUserId()).ifPresent(u -> {
            if (u.getEmailVerifiedAt() == null) { u.setEmailVerifiedAt(OffsetDateTime.now()); users.save(u); }
        });
        tokens.markUsed(t);
    }

    public boolean isVerified(UUID userId) { return users.findById(userId).map(u -> u.getEmailVerifiedAt() != null).orElse(false); }

    // ---- password reset ----------------------------------------------------------------------------------

    /** Always returns normally: the caller must not be able to tell whether the address has an account. */
    public void forgotPassword(String email) {
        String e = normalise(email);
        if (e == null || e.isBlank() || e.length() > 254) return;
        if (!actions.tryAcquire("forgot:" + e, 3, Duration.ofHours(1))) return;
        users.findByEmail(e).ifPresent(u ->
                mail.sendPasswordReset(u.getEmail(), u.getName(), tokens.issue(u.getId(), AuthTokens.RESET_PASSWORD, Duration.ofHours(1))));
    }

    /** Sets a new password and signs out every existing session. A bad password does not use up the link. */
    @Transactional
    public void resetPassword(String token, String newPassword) {
        checkPassword(newPassword);
        AuthTokenEntity t = tokens.find(token, AuthTokens.RESET_PASSWORD)
                .orElseThrow(() -> bad("This link is invalid or has expired. Request a new reset email."));
        UserEntity u = users.findById(t.getUserId()).orElseThrow(() -> bad("This link is invalid or has expired. Request a new reset email."));
        u.setPasswordHash(encoder.encode(newPassword));
        u.setTokenVersion(u.getTokenVersion() + 1); // every token issued before now stops working
        if (u.getEmailVerifiedAt() == null) u.setEmailVerifiedAt(OffsetDateTime.now()); // they just proved they own the inbox
        users.save(u);
        tokens.markUsed(t);
        tokens.retireUnused(u.getId(), AuthTokens.RESET_PASSWORD);
        limiter.reset(u.getEmail());
        mail.sendPasswordChanged(u.getEmail(), u.getName());
    }

    private Session session(UserEntity u, UUID workspaceId) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(u.getId().toString())
                .claim("ws", workspaceId.toString())
                .claim("email", u.getEmail())
                .claim("tv", u.getTokenVersion())
                .issuedAt(now).expiresAt(now.plus(TOKEN_TTL)).build();
        String token = jwt.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new Session(token, u.getId(), u.getEmail(), u.getName(), workspaceId, u.getEmailVerifiedAt() != null);
    }

    private static String normalise(String email) { return email == null ? null : email.trim().toLowerCase(Locale.ROOT); }
    private static ResponseStatusException bad(String m) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, m); }
    private static ResponseStatusException conflict() { return new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists."); }
}
