package vn.edu.library.server.security;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Protects LOGIN endpoint against brute-force attempts per username/IP key.
 */
public class LoginRateLimiter {
    private static final class AttemptState {
        int failures;
        long lockedUntilMs;
    }

    private final int maxFailures;
    private final long lockDurationMs;
    private final ConcurrentHashMap<String, AttemptState> attempts = new ConcurrentHashMap<>();

    public LoginRateLimiter(int maxFailures, int lockSeconds) {
        this.maxFailures = Math.max(1, maxFailures);
        this.lockDurationMs = Math.max(1, lockSeconds) * 1000L;
    }

    public long remainingLockSeconds(String key) {
        AttemptState state = attempts.get(key);
        if (state == null) {
            return 0;
        }
        long now = System.currentTimeMillis();
        synchronized (state) {
            if (state.lockedUntilMs > now) {
                return (state.lockedUntilMs - now + 999) / 1000;
            }
            return 0;
        }
    }

    public void recordFailure(String key) {
        AttemptState state = attempts.computeIfAbsent(key, k -> new AttemptState());
        long now = System.currentTimeMillis();
        synchronized (state) {
            if (state.lockedUntilMs > 0 && state.lockedUntilMs <= now) {
                state.failures = 0;
                state.lockedUntilMs = 0;
            }
            state.failures++;
            if (state.failures >= maxFailures) {
                state.lockedUntilMs = now + lockDurationMs;
            }
        }
    }

    public void recordSuccess(String key) {
        attempts.remove(key);
    }
}
