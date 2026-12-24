package com.suaoficina.auth;

public record AuthSession(AuthResponse response, String refreshToken, String challengeToken) {
}
