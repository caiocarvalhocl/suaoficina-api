package com.suaoficina.auth;

import com.suaoficina.exception.RateLimitException;
import com.suaoficina.exception.InvalidTokenException;
import org.springframework.security.core.AuthenticationException;
import java.util.function.Supplier;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@Component
@RequiredArgsConstructor
@Slf4j
public class AuthRateLimiter {
    private static final int MAX_KEYS = 10_000;
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private final Clock clock;
    private final ReentrantLock[] loginLocks = IntStream.range(0, 256)
            .mapToObj(index -> new ReentrantLock()).toArray(ReentrantLock[]::new);
    private final Map<LoginKey, ArrayDeque<Instant>> accounts = new LinkedHashMap<>();
    private final Map<String, ArrayDeque<Instant>> loginIps = new LinkedHashMap<>();
    private final Map<String, ArrayDeque<Instant>> refreshIps = new LinkedHashMap<>();
    private final ReentrantLock[] quoteLocks = IntStream.range(0, 256)
            .mapToObj(index -> new ReentrantLock()).toArray(ReentrantLock[]::new);
    private final Map<String, ArrayDeque<Instant>> quoteIps = new LinkedHashMap<>();
    private final Map<String, ArrayDeque<Instant>> quoteFailures = new LinkedHashMap<>();

    public <E extends Exception, F extends Exception> void quoteRequest(String ip, QuoteRequest<E, F> action)
            throws E, F {
        ReentrantLock lock = quoteLocks[Math.floorMod(ip.hashCode(), quoteLocks.length)];
        lock.lock();
        try {
            checkQuote(ip);
            if (action.execute() == 404) {
                recordQuoteFailure(ip);
            }
        } finally {
            lock.unlock();
        }
    }

    @FunctionalInterface
    public interface QuoteRequest<E extends Exception, F extends Exception> {
        int execute() throws E, F;
    }

    private synchronized void checkQuote(String ip) {
        Instant now = clock.instant();
        check(quoteIps, ip, ip, 60, now);
        check(quoteFailures, ip, ip, 10, now);
        record(quoteIps, ip, 60, now);
    }

    private synchronized void recordQuoteFailure(String ip) {
        record(quoteFailures, ip, 10, clock.instant());
    }

    public AuthSession authenticate(String email, String ip, Supplier<AuthSession> login) {
        ReentrantLock lock = loginLocks[Math.floorMod(ip.hashCode(), loginLocks.length)];
        lock.lock();
        try {
            checkLogin(email, ip);
            try {
                AuthSession response = login.get();
                if (response.challengeToken() == null) {
                    loginSucceeded(email, ip);
                }
                return response;
            } catch (AuthenticationException | InvalidTokenException ex) {
                loginFailed(email, ip);
                throw ex;
            }
        } finally {
            lock.unlock();
        }
    }

    public synchronized void checkLogin(String email, String ip) {
        Instant now = clock.instant();
        check(loginIps, ip, ip, 30, now);
        check(accounts, key(email, ip), ip, 5, now);
    }

    public synchronized void loginFailed(String email, String ip) {
        Instant now = clock.instant();
        record(loginIps, ip, 30, now);
        record(accounts, key(email, ip), 5, now);
    }

    public synchronized void loginSucceeded(String email, String ip) {
        accounts.remove(key(email, ip));
    }

    public synchronized void checkRefresh(String ip) {
        Instant now = clock.instant();
        check(refreshIps, ip, ip, 60, now);
        record(refreshIps, ip, 60, now);
    }

    private LoginKey key(String email, String ip) {
        return new LoginKey(email.trim().toLowerCase(Locale.ROOT), ip);
    }

    private <K> void check(Map<K, ArrayDeque<Instant>> attempts, K key, String ip, int limit, Instant now) {
        ArrayDeque<Instant> times = attempts.get(key);
        if (times == null) {
            return;
        }
        expire(times, now);
        if (times.size() >= limit) {
            long seconds = Duration.between(now, times.peek().plus(WINDOW)).toMillis();
            reject(ip, times.size(), Math.max(1, (seconds + 999) / 1000));
        }
    }

    private <K> void record(Map<K, ArrayDeque<Instant>> attempts, K key, int limit, Instant now) {
        ArrayDeque<Instant> times = attempts.get(key);
        if (times == null) {
            reclaim(attempts, now);
            if (attempts.size() >= MAX_KEYS) {
                attempts.remove(attempts.keySet().iterator().next());
            }
            times = new ArrayDeque<>();
            attempts.put(key, times);
        }
        expire(times, now);
        if (times.size() < limit) {
            times.add(now);
        }
    }

    private <K> void reclaim(Map<K, ArrayDeque<Instant>> attempts, Instant now) {
        if (attempts.size() >= MAX_KEYS) {
            attempts.values().removeIf(times -> {
                expire(times, now);
                return times.isEmpty();
            });
        }
    }

    private void expire(ArrayDeque<Instant> times, Instant now) {
        Instant cutoff = now.minus(WINDOW);
        while (!times.isEmpty() && !times.peek().isAfter(cutoff)) {
            times.remove();
        }
    }

    private void reject(String ip, int count, long seconds) {
        log.warn("Rate limit exceeded: ip={} count={}", ip.replaceAll("[\r\n]", ""), count);
        throw new RateLimitException(seconds);
    }

    private record LoginKey(String email, String ip) {
    }
}
