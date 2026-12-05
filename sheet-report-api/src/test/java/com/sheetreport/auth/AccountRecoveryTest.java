package com.sheetreport.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sheetreport.mail.EmailSender;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.auth.require-verified-email=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AccountRecoveryTest.CapturingMail.class)
class AccountRecoveryTest {

    record Mail(String to, String subject, String body) { }
    static final List<Mail> sent = Collections.synchronizedList(new ArrayList<>());

    @TestConfiguration
    static class CapturingMail {
        @Bean @Primary EmailSender capturingSender() { return (to, subject, body) -> sent.add(new Mail(to, subject, body)); }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AuthTokenRepository tokenRepo;

    private static final String PASSWORD = "correct horse battery";
    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");

    private record User(String email, String token) { }

    private List<Mail> mailTo(String email) { synchronized (sent) { return sent.stream().filter(m -> m.to().equals(email)).toList(); } }
    private Mail lastMail(String email, String subjectPart) {
        List<Mail> m = mailTo(email).stream().filter(x -> x.subject().contains(subjectPart)).toList();
        assertFalse(m.isEmpty(), "expected a '" + subjectPart + "' email to " + email);
        return m.get(m.size() - 1);
    }
    private String tokenIn(Mail m) { Matcher x = TOKEN.matcher(m.body()); assertTrue(x.find(), m.body()); return x.group(1); }

    private String call(String path, Object body, String bearer) throws Exception {
        MockHttpServletRequestBuilder b = post(path).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        if (bearer != null) b.header("Authorization", "Bearer " + bearer);
        return mvc.perform(b).andReturn().getResponse().getContentAsString();
    }
    private int statusOf(String path, Object body, String bearer) throws Exception {
        MockHttpServletRequestBuilder b = post(path).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        if (bearer != null) b.header("Authorization", "Bearer " + bearer);
        return mvc.perform(b).andReturn().getResponse().getStatus();
    }

    private User register() throws Exception {
        String email = "r-" + UUID.randomUUID() + "@example.com";
        JsonNode n = json.readTree(call("/api/auth/register", Map.of("email", email, "password", PASSWORD), null));
        assertFalse(n.get("emailVerified").asBoolean());
        return new User(email, n.get("token").asText());
    }

    private boolean verified(User u) throws Exception {
        return json.readTree(mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + u.token())).andReturn().getResponse().getContentAsString())
                .get("emailVerified").asBoolean();
    }

    private int generate(User u) throws Exception {
        return statusOf("/api/reports/generate", Map.of("spec", Map.of("title", "R", "sections", List.of()), "rows", List.of()), u.token());
    }

    // ---- email verification -------------------------------------------------------------------------

    @Test void signUpEmailsALinkAndStoresOnlyItsHash() throws Exception {
        User u = register();
        Mail m = lastMail(u.email(), "Verify");
        String raw = tokenIn(m);
        assertTrue(tokenRepo.findByTokenHash(raw).isEmpty(), "the raw token must not be stored");
        assertTrue(tokenRepo.findByTokenHash(AuthTokens.hash(raw)).isPresent());
        assertFalse(verified(u));
    }

    @Test void verifyingWorksOnceAndOnlyForTheRightKindOfLink() throws Exception {
        User u = register();
        String raw = tokenIn(lastMail(u.email(), "Verify"));
        assertEquals(400, statusOf("/api/auth/reset-password", Map.of("token", raw, "password", "another long password"), null)); // wrong type
        assertEquals(400, statusOf("/api/auth/verify-email", Map.of("token", "garbage"), null));
        assertEquals(200, statusOf("/api/auth/verify-email", Map.of("token", raw), null));
        assertTrue(verified(u));
        assertEquals(400, statusOf("/api/auth/verify-email", Map.of("token", raw), null)); // single use
    }

    @Test void expiredVerificationLinkIsRejected() throws Exception {
        User u = register();
        String raw = tokenIn(lastMail(u.email(), "Verify"));
        AuthTokenEntity t = tokenRepo.findByTokenHash(AuthTokens.hash(raw)).orElseThrow();
        t.setExpiresAt(OffsetDateTime.now().minusMinutes(1));
        tokenRepo.save(t);
        assertEquals(400, statusOf("/api/auth/verify-email", Map.of("token", raw), null));
        assertFalse(verified(u));
    }

    @Test void unverifiedUsersCannotCreateReportsUntilTheyVerify() throws Exception {
        User u = register();
        assertEquals(403, generate(u));
        String body = mvc.perform(post("/api/reports/generate").header("Authorization", "Bearer " + u.token()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"spec\":{\"title\":\"R\",\"sections\":[]},\"rows\":[]}")).andReturn().getResponse().getContentAsString();
        assertTrue(body.contains("Verify your email"), body);
        assertEquals(403, statusOf("/api/exports", Map.of("reportVersionId", UUID.randomUUID().toString()), u.token()));
        statusOf("/api/auth/verify-email", Map.of("token", tokenIn(lastMail(u.email(), "Verify"))), null);
        assertEquals(200, generate(u));
    }

    @Test void resendRetiresTheOldLinkAndIsRateLimited() throws Exception {
        User u = register();
        String first = tokenIn(lastMail(u.email(), "Verify"));
        assertEquals(200, statusOf("/api/auth/resend-verification", Map.of(), u.token()));
        String second = tokenIn(lastMail(u.email(), "Verify"));
        assertNotEquals(first, second);
        assertEquals(400, statusOf("/api/auth/verify-email", Map.of("token", first), null)); // old link no longer works
        assertEquals(200, statusOf("/api/auth/resend-verification", Map.of(), u.token()));
        assertEquals(200, statusOf("/api/auth/resend-verification", Map.of(), u.token()));
        assertEquals(429, statusOf("/api/auth/resend-verification", Map.of(), u.token())); // 3 per 15 minutes
        assertEquals(401, statusOf("/api/auth/resend-verification", Map.of(), null));
    }

    @Test void alreadyVerifiedAccountsGetNoFurtherEmails() throws Exception {
        User u = register();
        statusOf("/api/auth/verify-email", Map.of("token", tokenIn(lastMail(u.email(), "Verify"))), null);
        int before = mailTo(u.email()).size();
        assertEquals(200, statusOf("/api/auth/resend-verification", Map.of(), u.token()));
        assertEquals(before, mailTo(u.email()).size());
    }

    // ---- password reset -----------------------------------------------------------------------------

    @Test void forgotPasswordAnswersTheSameWhetherOrNotTheAccountExists() throws Exception {
        User u = register();
        String known = call("/api/auth/forgot-password", Map.of("email", u.email().toUpperCase()), null);
        String unknownEmail = "nobody-" + UUID.randomUUID() + "@example.com";
        String unknown = call("/api/auth/forgot-password", Map.of("email", unknownEmail), null);
        assertEquals(known, unknown);
        assertFalse(mailTo(u.email()).stream().noneMatch(m -> m.subject().contains("Reset")));
        assertTrue(mailTo(unknownEmail).isEmpty());
        assertEquals(200, statusOf("/api/auth/forgot-password", Map.of("email", ""), null));
    }

    @Test void forgotPasswordSendsAtMostThreeEmailsAnHourWithoutRevealingTheLimit() throws Exception {
        User u = register();
        for (int i = 0; i < 5; i++) assertEquals(200, statusOf("/api/auth/forgot-password", Map.of("email", u.email()), null));
        assertEquals(3, mailTo(u.email()).stream().filter(m -> m.subject().contains("Reset")).count());
    }

    @Test void resettingChangesThePasswordSignsEveryoneOutAndUsesUpTheLink() throws Exception {
        User u = register();
        statusOf("/api/auth/forgot-password", Map.of("email", u.email()), null);
        String raw = tokenIn(lastMail(u.email(), "Reset"));

        // A too-weak password is refused and does not burn the link.
        assertEquals(400, statusOf("/api/auth/reset-password", Map.of("token", raw, "password", "short"), null));
        assertEquals(400, statusOf("/api/auth/reset-password", Map.of("token", "nope", "password", "a perfectly fine passphrase"), null));
        assertEquals(200, statusOf("/api/auth/reset-password", Map.of("token", raw, "password", "a perfectly fine passphrase"), null));

        // Old sessions die; the old password stops working; the new one works.
        assertEquals(401, mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + u.token())).andReturn().getResponse().getStatus());
        assertEquals(401, statusOf("/api/auth/login", Map.of("email", u.email(), "password", PASSWORD), null));
        String login = call("/api/auth/login", Map.of("email", u.email(), "password", "a perfectly fine passphrase"), null);
        String fresh = json.readTree(login).get("token").asText();
        assertEquals(200, mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + fresh)).andReturn().getResponse().getStatus());

        // Single use, with a heads-up email, and proving the inbox counts as verifying it.
        assertEquals(400, statusOf("/api/auth/reset-password", Map.of("token", raw, "password", "yet another passphrase"), null));
        assertNotNull(lastMail(u.email(), "password was changed"));
        assertTrue(verified(new User(u.email(), fresh)));
    }

    @Test void expiredResetLinkIsRejected() throws Exception {
        User u = register();
        statusOf("/api/auth/forgot-password", Map.of("email", u.email()), null);
        String raw = tokenIn(lastMail(u.email(), "Reset"));
        AuthTokenEntity t = tokenRepo.findByTokenHash(AuthTokens.hash(raw)).orElseThrow();
        t.setExpiresAt(OffsetDateTime.now().minusSeconds(5));
        tokenRepo.save(t);
        assertEquals(400, statusOf("/api/auth/reset-password", Map.of("token", raw, "password", "a perfectly fine passphrase"), null));
    }

    @Test void aNewResetRequestRetiresTheEarlierLink() throws Exception {
        User u = register();
        statusOf("/api/auth/forgot-password", Map.of("email", u.email()), null);
        String first = tokenIn(lastMail(u.email(), "Reset"));
        statusOf("/api/auth/forgot-password", Map.of("email", u.email()), null);
        String second = tokenIn(lastMail(u.email(), "Reset"));
        assertEquals(400, statusOf("/api/auth/reset-password", Map.of("token", first, "password", "a perfectly fine passphrase"), null));
        assertEquals(200, statusOf("/api/auth/reset-password", Map.of("token", second, "password", "a perfectly fine passphrase"), null));
    }

    // ---- error messages the sign-in screens rely on -----------------------------------------------------

    @Test void errorsCarryTheRealReasonForTheUi() throws Exception {
        assertEquals("{\"error\":\"Invalid email or password.\"}", call("/api/auth/login", Map.of("email", "x@example.com", "password", "y"), null));
        assertTrue(call("/api/auth/register", Map.of("email", "a@example.com", "password", "short"), null).contains("at least 10 characters"));
    }
}
