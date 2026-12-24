package com.suaoficina.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class RefreshCookie {

    private final String name;
    private final boolean secure;
    private final String path;
    private final Duration lifetime;

    public RefreshCookie(@Value("${app.auth.refresh-cookie-name}") String name,
            @Value("${app.auth.refresh-cookie-secure}") boolean secure,
            @Value("${app.auth.refresh-cookie-path}") String path,
            @Value("${jwt.refresh-expiration}") long expiration) {
        this.name = name;
        this.secure = secure;
        this.path = path;
        this.lifetime = Duration.ofMillis(expiration);
    }

    public ResponseEntity<AuthResponse> sessionResponse(AuthSession session) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie(session.refreshToken(), lifetime))
                .body(session.response());
    }

    public String clear() {
        return cookie("", Duration.ZERO);
    }

    private String cookie(String value, Duration maxAge) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Strict")
                .path(path)
                .maxAge(maxAge)
                .build().toString();
    }
}
