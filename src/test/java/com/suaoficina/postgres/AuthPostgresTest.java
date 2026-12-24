package com.suaoficina.postgres;

import com.suaoficina.auth.AuthService;
import com.suaoficina.auth.LoginRequest;
import com.suaoficina.auth.RefreshTokenRepository;
import com.suaoficina.exception.InvalidTokenException;
import com.suaoficina.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import static org.assertj.core.api.Assertions.*;

class AuthPostgresTest extends PostgresQueryTest {
    @Autowired
    private AuthService authService;

    @Autowired
    private RefreshTokenRepository refreshTokens;

    @Autowired
    private UserRepository users;

    @Test
    void rotationPersistsReuseRevocation() {
        var session = authService.login(new LoginRequest("admin@test.com", "secret123"));
        var rotated = authService.refreshToken(session.refreshToken());
        assertThat(rotated.refreshToken()).isNotEqualTo(session.refreshToken());
        assertThatThrownBy(() -> authService.refreshToken(session.refreshToken()))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessage("Sessão inválida. Faça login novamente.");
        assertThatThrownBy(() -> authService.refreshToken(rotated.refreshToken()))
                .isInstanceOf(InvalidTokenException.class);
        assertThat(users.findByEmail("admin@test.com").orElseThrow().getTokenVersion()).isEqualTo(1);
        assertThat(refreshTokens.findAll()).hasSize(2).allMatch(token -> token.getRevokedAt() != null);
    }
}
