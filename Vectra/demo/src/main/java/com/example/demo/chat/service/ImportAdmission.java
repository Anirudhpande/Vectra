package com.example.demo.chat.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;

/** Bounds both server-wide work and repeated imports by one signed-in user. */
@Component
public class ImportAdmission {
    private final Semaphore concurrent;
    private final int maxPerWindow;
    private final Duration window;
    private final Clock clock = Clock.systemUTC();
    private final Map<String, ArrayDeque<Instant>> requests = new HashMap<>();

    public ImportAdmission(
            @Value("${vectra.import.max-concurrent:2}") int maxConcurrent,
            @Value("${vectra.import.rate-limit-per-user:5}") int maxPerWindow,
            @Value("${vectra.import.rate-limit-window:PT1M}") Duration window
    ) {
        if (maxConcurrent < 1 || maxPerWindow < 1 || window.isNegative() || window.isZero()) {
            throw new IllegalArgumentException("Import admission limits must be positive");
        }
        this.concurrent = new Semaphore(maxConcurrent);
        this.maxPerWindow = maxPerWindow;
        this.window = window;
    }

    public Permit acquire(Authentication authentication) {
        String user = authentication == null || authentication.getName() == null
                ? "anonymous" : authentication.getName();
        Instant now = clock.instant();
        synchronized (requests) {
            ArrayDeque<Instant> timestamps = requests.computeIfAbsent(user, ignored -> new ArrayDeque<>());
            Instant cutoff = now.minus(window);
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) timestamps.removeFirst();
            if (timestamps.size() >= maxPerWindow) {
                throw new ConversationImportException(ConversationImportException.Kind.RATE_LIMITED,
                        "Too many imports. Please wait before trying again.");
            }
            if (!concurrent.tryAcquire()) {
                throw new ConversationImportException(ConversationImportException.Kind.RATE_LIMITED,
                        "Import capacity is busy. Please try again shortly.");
            }
            timestamps.addLast(now);
        }
        return new Permit();
    }

    public final class Permit implements AutoCloseable {
        private boolean released;
        @Override public void close() {
            if (!released) { released = true; concurrent.release(); }
        }
    }
}
