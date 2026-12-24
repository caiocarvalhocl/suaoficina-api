package com.suaoficina.auth;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.time.Instant;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class PasswordResetRateLimiter {
    private static final int MAX_KEYS = 10_000;
    private final Clock clock;
    private final Map<String, ArrayDeque<Instant>> emails = new HashMap<>();
    private final Map<String, ArrayDeque<Instant>> ips = new HashMap<>();

    public synchronized boolean allow(String email, String ip) {
        Instant now = clock.instant();
        Instant cutoff = now.minus(Duration.ofHours(1));
        return record(ips, ip, 20, now, cutoff)
                && record(emails, email.trim().toLowerCase(Locale.ROOT), 3, now, cutoff);
    }

    private boolean record(Map<String, ArrayDeque<Instant>> attempts, String key, int limit,
            Instant now, Instant cutoff) {
        ArrayDeque<Instant> times = attempts.get(key);
        if (times == null) {
            if (attempts.size() >= MAX_KEYS) {
                attempts.values().removeIf(entries -> {
                    expire(entries, cutoff);
                    return entries.isEmpty();
                });
                if (attempts.size() >= MAX_KEYS) {
                    return false;
                }
            }
            times = new ArrayDeque<>();
            attempts.put(key, times);
        }
        expire(times, cutoff);
        if (times.size() >= limit) {
            return false;
        }
        times.add(now);
        return true;
    }

    private void expire(ArrayDeque<Instant> times, Instant cutoff) {
        while (!times.isEmpty() && !times.peek().isAfter(cutoff)) {
            times.remove();
        }
    }
}
