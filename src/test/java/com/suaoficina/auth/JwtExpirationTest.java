package com.suaoficina.auth;

import com.suaoficina.user.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.Clock;
import java.time.Instant;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtExpirationTest {
    @Test
    void configuredExpirationUsesClock() {
        Clock clock = mock(Clock.class);
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        when(clock.instant()).thenReturn(now);
        var jwt = new JwtService(clock);
        ReflectionTestUtils.setField(jwt, "secretKey", "dGVzdC1zZWNyZXQtZm9yLWgyLWludGVncmF0aW9uLXRlc3Rz");
        ReflectionTestUtils.setField(jwt, "jwtExpiration", 2000L);
        ReflectionTestUtils.setField(jwt, "refreshExpiration", 10000L);
        User user = User.builder().email("user@test.com").active(true).build();
        String access = jwt.generateToken(user);
        String refresh = jwt.generateRefreshToken(user);
        assertThat(jwt.extractClaim(access, Claims::getExpiration).toInstant()).isEqualTo(now.plusSeconds(2));
        assertThat(jwt.extractClaim(refresh, Claims::getExpiration).toInstant()).isEqualTo(now.plusSeconds(10));
        when(clock.instant()).thenReturn(now.plusSeconds(3));
        assertThatThrownBy(() -> jwt.isTokenValid(access, user, jwt.getTypeAccess())).isInstanceOf(ExpiredJwtException.class);
        assertThat(jwt.isTokenValid(refresh, user, jwt.getTypeRefresh())).isTrue();
    }
}
