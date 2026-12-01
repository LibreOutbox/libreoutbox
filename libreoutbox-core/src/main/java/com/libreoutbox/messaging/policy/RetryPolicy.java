// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.policy;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Backoff between delivery attempts, taken from Open Email Sequences: 5 s doubled per failed
 * attempt (10 s, 20 s, 40 s, ...) up to 1 h, plus up to 20% random jitter so messages that failed
 * together do not retry in lockstep. With the default 12 attempts a provider outage of about three
 * hours delays email instead of failing it.
 */
@Component
public class RetryPolicy {
    private static final long BASE_SECONDS = 5;
    private static final long MAX_SECONDS = 3600;
    private static final int MAX_SHIFT = 10;
    private static final double MAX_JITTER = 0.2;

    private final DoubleSupplier random;

    @Autowired
    public RetryPolicy() {
        this(() -> ThreadLocalRandom.current().nextDouble());
    }

    /** A policy with the given source of jitter, uniform in {@code [0, 1)} (for tests). */
    public RetryPolicy(DoubleSupplier random) {
        this.random = random;
    }

    /** The delay before the next attempt after {@code attempts} failed attempts (1-based). */
    public Duration backoff(int attempts) {
        int shift = Math.clamp(attempts, 0, MAX_SHIFT);
        long seconds = Math.min(MAX_SECONDS, BASE_SECONDS << shift);
        long jitterMillis = (long) (seconds * 1000 * MAX_JITTER * random.getAsDouble());

        return Duration.ofSeconds(seconds).plusMillis(jitterMillis);
    }
}
