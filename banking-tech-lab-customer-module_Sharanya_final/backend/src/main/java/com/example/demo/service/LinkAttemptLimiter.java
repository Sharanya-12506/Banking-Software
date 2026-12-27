package com.example.demo.service;

import com.example.demo.exception.TooManyAttemptsException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brute-force protection for "link my account": 5 wrong attempts lock the login out of linking for 15 minutes.
 * In-memory, so it is per application instance; move it to the database or a cache if you scale out.
 */
@Component
public class LinkAttemptLimiter {

    private static final int MAX_FAILURES = 5;
    private static final Duration LOCK_FOR = Duration.ofMinutes(15);

    private static final class State {
        private int failures;
        private Instant lockedUntil;
    }

    private final ConcurrentHashMap<String, State> states = new ConcurrentHashMap<>();

    public void checkAllowed(String key) {
        State state = states.get(key);
        if (state == null) {
            return;
        }
        synchronized (state) {
            if (state.lockedUntil != null && Instant.now().isBefore(state.lockedUntil)) {
                throw new TooManyAttemptsException("Too many failed attempts. Try again in 15 minutes or ask your branch for help.");
            }
        }
    }

    public void recordFailure(String key) {
        State state = states.computeIfAbsent(key, k -> new State());
        synchronized (state) {
            if (state.lockedUntil != null && Instant.now().isAfter(state.lockedUntil)) {
                state.failures = 0;
                state.lockedUntil = null;
            }
            state.failures++;
            if (state.failures >= MAX_FAILURES) {
                state.lockedUntil = Instant.now().plus(LOCK_FOR);
            }
        }
    }

    public void reset(String key) {
        states.remove(key);
    }
}
