// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.messaging.config.FeedbackProperties;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Limits webhook calls per provider and minute on this API node (fixed windows, bounded memory). It
 * protects the database from a misbehaving or abusive sender; providers retry throttled calls.
 * Calls with unknown tokens never reach it (they answer 404 before any write).
 */
@Component
public class FeedbackRateLimiter {
    private static final int MAX_TRACKED = 10_000;
    private static final long WINDOW_SECONDS = 60;

    private final int limit;
    private final Clock clock;
    private final Map<UUID, long[]> windows = new ConcurrentHashMap<>();

    public FeedbackRateLimiter(FeedbackProperties properties, Clock clock) {
        this.limit = properties.requestsPerMinute();
        this.clock = clock;
    }

    /** Counts a call of the provider; false when it is over the limit. */
    public boolean tryAcquire(UUID providerId) {
        long window = clock.instant().getEpochSecond() / WINDOW_SECONDS;

        if (windows.size() > MAX_TRACKED) {
            windows.values().removeIf(entry -> entry[0] != window);
        }

        long[] state =
                windows.compute(
                        providerId,
                        (id, current) ->
                                current == null || current[0] != window
                                        ? new long[] {window, 1}
                                        : new long[] {window, current[1] + 1});

        return state[1] <= limit;
    }
}
