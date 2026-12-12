package com.assetproof.security;

import com.assetproof.config.AppProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Throttles repeated failed logins per email (SRS 13.6 "unrestricted API requests").
 * In-memory: adequate for a single-instance MVP; move to a shared store when scaling out.
 */
@Component
public class LoginAttemptService {

    private record Attempts(int failures, Instant firstFailure) {
    }

    private final ConcurrentHashMap<String, Attempts> attempts = new ConcurrentHashMap<>();
    private final int maxFailures;
    private final Duration window;

    public LoginAttemptService(AppProperties properties) {
        this.maxFailures = properties.security() == null ? 5 : properties.security().loginMaxFailures();
        this.window = Duration.ofMinutes(properties.security() == null ? 15 : properties.security().loginLockoutMinutes());
    }

    public boolean isBlocked(String email) {
        Attempts a = attempts.get(key(email));
        if (a == null) return false;
        if (a.firstFailure().plus(window).isBefore(Instant.now())) {
            attempts.remove(key(email));
            return false;
        }
        return a.failures() >= maxFailures;
    }

    public void recordFailure(String email) {
        attempts.compute(key(email), (k, a) -> {
            Instant now = Instant.now();
            if (a == null || a.firstFailure().plus(window).isBefore(now)) {
                return new Attempts(1, now);
            }
            return new Attempts(a.failures() + 1, a.firstFailure());
        });
    }

    public void recordSuccess(String email) {
        attempts.remove(key(email));
    }

    private static String key(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
