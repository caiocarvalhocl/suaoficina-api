package com.suaoficina.auth;

import org.junit.jupiter.api.Test;
import java.time.Clock;
import java.time.Instant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class PasswordResetRateLimiterTest {
    @Test
    void capsKeysAndReclaimsExpiredEntries() {
        Clock clock = mock(Clock.class);
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        when(clock.instant()).thenReturn(now);
        var limiter = new PasswordResetRateLimiter(clock);
        for (int i = 0; i < 10_000; i++) {
            assertThat(limiter.allow(i + "@test.com", "ip" + i)).isTrue();
        }
        assertThat(limiter.allow("new@test.com", "new-ip")).isFalse();
        assertThat(limiter.allow("new@test.com", "ip0")).isFalse();
        assertThat(limiter.allow("  0@TEST.COM ", "ip0")).isTrue();
        assertThat(limiter.allow("0@test.com", "ip0")).isTrue();
        assertThat(limiter.allow("0@test.com", "ip0")).isFalse();
        when(clock.instant()).thenReturn(now.plusSeconds(3600));
        assertThat(limiter.allow("new@test.com", "new-ip")).isTrue();
    }

    @Test
    void limitsEmailAndIpAndExpiresAttempts() {
        Clock clock = mock(Clock.class);
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        when(clock.instant()).thenReturn(now);
        var limiter = new PasswordResetRateLimiter(clock);
        for (int i = 0; i < 3; i++) {
            assertThat(limiter.allow("same@test.com", "ip")).isTrue();
        }
        assertThat(limiter.allow("same@test.com", "ip")).isFalse();
        for (int i = 0; i < 16; i++) {
            assertThat(limiter.allow(i + "@test.com", "ip")).isTrue();
        }
        assertThat(limiter.allow("other@test.com", "ip")).isFalse();
        when(clock.instant()).thenReturn(now.plusSeconds(3600));
        assertThat(limiter.allow("same@test.com", "ip")).isTrue();
    }
}
