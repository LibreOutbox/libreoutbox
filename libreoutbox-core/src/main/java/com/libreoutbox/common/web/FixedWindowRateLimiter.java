// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.web;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A per-node fixed-window rate limiter for abuse protection of public endpoints (OAuth token and
 * authorization endpoints, client metadata document fetches, the MCP endpoint). Counters live in
 * memory, so the effective limit of a cluster is the per-node limit times the number of API nodes;
 * that is enough to stop floods without a database write per request. Memory is bounded: counters
 * are dropped when the window rolls over, and once {@code maxKeys} distinct keys were seen in one
 * window new keys are refused (fail closed) until the next window.
 */
public final class FixedWindowRateLimiter {
    private final int limit;
    private final long windowMillis;
    private final int maxKeys;
    private final Clock clock;

    private volatile Window current;

    public FixedWindowRateLimiter(int limit, Duration window, int maxKeys, Clock clock) {
        if (limit < 1 || window.isNegative() || window.isZero() || maxKeys < 1) {
            throw new IllegalArgumentException("limit, window and maxKeys must be positive");
        }

        this.limit = limit;
        this.windowMillis = window.toMillis();
        this.maxKeys = maxKeys;
        this.clock = clock;
        this.current = new Window(windowStart(clock.instant()));
    }

    /** Counts one request for {@code key}; false when the key exceeded the limit in this window. */
    public boolean tryAcquire(String key) {
        Window window = window(clock.instant());
        AtomicInteger counter = window.counters.get(key);

        if (counter == null) {
            if (window.counters.size() >= maxKeys) {
                return false;
            }

            counter = window.counters.computeIfAbsent(key, ignored -> new AtomicInteger());
        }

        return counter.incrementAndGet() <= limit;
    }

    /** Seconds until the current window ends (for {@code Retry-After}). */
    public long retryAfterSeconds() {
        long now = clock.millis();
        long end = windowStart(Instant.ofEpochMilli(now)) + windowMillis;

        return Math.max(1, (end - now + 999) / 1000);
    }

    private Window window(Instant now) {
        long start = windowStart(now);
        Window window = current;

        if (window.start != start) {
            synchronized (this) {
                if (current.start != start) {
                    current = new Window(start);
                }

                window = current;
            }
        }

        return window;
    }

    private long windowStart(Instant now) {
        long millis = now.toEpochMilli();

        return millis - Math.floorMod(millis, windowMillis);
    }

    private static final class Window {
        private final long start;
        private final ConcurrentHashMap<String, AtomicInteger> counters = new ConcurrentHashMap<>();

        private Window(long start) {
            this.start = start;
        }
    }
}
