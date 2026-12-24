package com.suaoficina.auth;

import com.suaoficina.exception.RateLimitException;
import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.time.Instant;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthRateLimiterTest {
    @Test
    void limitsFailuresAndExpiresEntries() {
        Clock clock = mock(Clock.class);
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        when(clock.instant()).thenReturn(now);
        var limiter = new AuthRateLimiter(clock);
        for (int i = 0; i < 5; i++) {
            limiter.checkLogin("same@test.com", "ip");
            limiter.loginFailed(" SAME@test.com ", "ip");
        }
        assertThatThrownBy(() -> limiter.checkLogin("same@test.com", "ip"))
                .isInstanceOfSatisfying(RateLimitException.class, ex -> assertThat(ex.getRetryAfter()).isEqualTo(900));
        assertThatCode(() -> limiter.checkLogin("same@test.com", "other-ip")).doesNotThrowAnyException();
        for (int i = 0; i < 25; i++) {
            limiter.checkLogin(i + "@test.com", "ip");
            limiter.loginFailed(i + "@test.com", "ip");
        }
        assertThatThrownBy(() -> limiter.checkLogin("new@test.com", "ip")).isInstanceOf(RateLimitException.class);
        when(clock.instant()).thenReturn(now.plusSeconds(900));
        assertThatCode(() -> limiter.checkLogin("same@test.com", "ip")).doesNotThrowAnyException();
    }

    @Test
    void capsKeysAndReclaimsEntries() {
        Clock clock = mock(Clock.class);
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        when(clock.instant()).thenReturn(now);
        var limiter = new AuthRateLimiter(clock);
        for (int i = 0; i < 10_000; i++) {
            limiter.checkLogin(i + "@test.com", "ip" + i);
            limiter.loginFailed(i + "@test.com", "ip" + i);
            limiter.checkRefresh("ip" + i);
        }
        assertThatCode(() -> limiter.checkLogin("new@test.com", "new-ip")).doesNotThrowAnyException();
        limiter.loginFailed("new@test.com", "new-ip");
        assertThatCode(() -> limiter.checkRefresh("new-ip")).doesNotThrowAnyException();
        for (String field : java.util.List.of("accounts", "loginIps", "refreshIps")) {
            var keys = (java.util.Map<?, ?>) org.springframework.test.util.ReflectionTestUtils.getField(limiter, field);
            assertThat(keys).hasSize(10_000);
        }
        when(clock.instant()).thenReturn(now.plusSeconds(900));
        assertThatCode(() -> limiter.checkLogin("new@test.com", "new-ip")).doesNotThrowAnyException();
        assertThatCode(() -> limiter.checkRefresh("new-ip")).doesNotThrowAnyException();
    }

    @Test
    void successClearsOnlyEmailAndIpKey() {
        var limiter = new AuthRateLimiter(Clock.systemUTC());
        for (int i = 0; i < 4; i++) {
            limiter.loginFailed("same@test.com", "ip");
        }
        limiter.loginSucceeded("same@test.com", "ip");
        for (int i = 0; i < 5; i++) {
            limiter.checkLogin("same@test.com", "ip");
            limiter.loginFailed("same@test.com", "ip");
        }
        assertThatThrownBy(() -> limiter.checkLogin("same@test.com", "ip")).isInstanceOf(RateLimitException.class);
        for (int i = 0; i < 21; i++) {
            limiter.loginFailed(i + "@test.com", "ip");
        }
        assertThatThrownBy(() -> limiter.checkLogin("new@test.com", "ip")).isInstanceOf(RateLimitException.class);
    }
}
