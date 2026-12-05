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

    @PostMapping("/register")
    public AuthService.Session register(@RequestBody RegisterRequest r) { return auth.register(r.email(), r.name(), r.password()); }

    @PostMapping("/login")
    public AuthService.Session login(@RequestBody LoginRequest r) { return auth.login(r.email(), r.password()); }

    @GetMapping("/me")
    public Map<String, Object> me(@AuthenticationPrincipal Jwt jwt) {
        return Map.of("userId", UUID.fromString(jwt.getSubject()), "email", jwt.getClaimAsString("email"),
                "workspaceId", UUID.fromString(jwt.getClaimAsString("ws")));
    }
}
