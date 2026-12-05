package com.sheetreport.auth;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public record RegisterRequest(String email, String name, String password) { }
    public record LoginRequest(String email, String password) { }

    private final AuthService auth;

    public AuthController(AuthService auth) { this.auth = auth; }

    public record TokenRequest(String token) { }
    public record ForgotRequest(String email) { }
    public record ResetRequest(String token, String password) { }

    @PostMapping("/register")
    public AuthService.Session register(@RequestBody RegisterRequest r) {
        AuthService.Session session = auth.register(r.email(), r.name(), r.password());
        auth.sendVerificationEmail(session.userId());
        return session;
    }

    @PostMapping("/verify-email")
    public Map<String, String> verifyEmail(@RequestBody TokenRequest r) {
        auth.verifyEmail(r.token());
        return Map.of("message", "Your email is verified.");
    }

    @PostMapping("/resend-verification")
    public Map<String, String> resend(@AuthenticationPrincipal Jwt jwt) {
        auth.resendVerification(UUID.fromString(jwt.getSubject()));
        return Map.of("message", "If your email is not verified yet, we've sent a new link.");
    }

    @PostMapping("/forgot-password")
    public Map<String, String> forgot(@RequestBody ForgotRequest r) {
        auth.forgotPassword(r.email());
        return Map.of("message", "If an account exists for that email, we've sent a link to reset the password.");
    }

    @PostMapping("/reset-password")
    public Map<String, String> reset(@RequestBody ResetRequest r) {
        auth.resetPassword(r.token(), r.password());
        return Map.of("message", "Your password has been changed. Sign in with your new password.");
    }

    @PostMapping("/login")
    public AuthService.Session login(@RequestBody LoginRequest r) { return auth.login(r.email(), r.password()); }

    @GetMapping("/me")
    public Map<String, Object> me(@AuthenticationPrincipal Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return Map.of("userId", userId, "email", jwt.getClaimAsString("email"),
                "workspaceId", UUID.fromString(jwt.getClaimAsString("ws")), "emailVerified", auth.isVerified(userId));
    }
}
