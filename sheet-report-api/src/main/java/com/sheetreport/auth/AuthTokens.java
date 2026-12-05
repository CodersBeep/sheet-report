package com.sheetreport.auth;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/** Issues and checks single-use emailed tokens. The raw token only ever exists in the email; the database holds its hash. */
@Service
public class AuthTokens {

    public static final String VERIFY_EMAIL = "VERIFY_EMAIL";
    public static final String RESET_PASSWORD = "RESET_PASSWORD";

    private final AuthTokenRepository repo;
    private final SecureRandom random = new SecureRandom();

    AuthTokens(AuthTokenRepository repo) { this.repo = repo; }

    /** Creates a fresh token and retires any earlier unused token of the same type for that user. */
    @Transactional
    public String issue(UUID userId, String type, Duration ttl) {
        retireUnused(userId, type);
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        AuthTokenEntity t = new AuthTokenEntity();
        t.setId(UUID.randomUUID());
        t.setUserId(userId);
        t.setType(type);
        t.setTokenHash(hash(raw));
        t.setExpiresAt(OffsetDateTime.now().plus(ttl));
        repo.save(t);
        return raw;
    }

    /** The token if it exists, has the right type, is unused and has not expired. Does not consume it. */
    public Optional<AuthTokenEntity> find(String raw, String type) {
        if (raw == null || raw.isBlank() || raw.length() > 100) return Optional.empty();
        return repo.findByTokenHash(hash(raw))
                .filter(t -> t.getType().equals(type) && t.getUsedAt() == null && t.getExpiresAt().isAfter(OffsetDateTime.now()));
    }

    @Transactional
    public void markUsed(AuthTokenEntity t) {
        t.setUsedAt(OffsetDateTime.now());
        repo.save(t);
    }

    @Transactional
    public void retireUnused(UUID userId, String type) {
        OffsetDateTime now = OffsetDateTime.now();
        repo.findByUserIdAndTypeAndUsedAtIsNull(userId, type).forEach(t -> { t.setUsedAt(now); repo.save(t); });
    }

    static String hash(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
