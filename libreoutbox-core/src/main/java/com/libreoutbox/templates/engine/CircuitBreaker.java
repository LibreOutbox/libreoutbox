// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * A minimal circuit breaker per renderer replica: after {@code threshold} consecutive failures the
 * circuit opens and rejects calls for {@code openDuration}; then one trial call is let through,
 * which closes the circuit on success or opens it again on failure.
 */
public final class CircuitBreaker {
    /** The state as reported in health details and metrics. */
    public enum State {
        CLOSED,
        OPEN,
        HALF_OPEN
    }

    private final int threshold;
    private final Duration openDuration;
    private final Clock clock;
    private int failures;
    private Instant openUntil;
    private boolean trialInFlight;

    public CircuitBreaker(int threshold, Duration openDuration, Clock clock) {
        this.threshold = threshold;
        this.openDuration = openDuration;
        this.clock = clock;
    }

    /** Whether a call may go out now; a true answer in the half-open state reserves the trial. */
    public synchronized boolean tryAcquire() {
        if (openUntil == null) {
            return true;
        }

        if (clock.instant().isBefore(openUntil) || trialInFlight) {
            return false;
        }

        trialInFlight = true;

        return true;
    }

    /** The replica answered: close the circuit. */
    public synchronized void onSuccess() {
        failures = 0;
        openUntil = null;
        trialInFlight = false;
    }

    /** The replica failed (connection error, timeout, server error): count it. */
    public synchronized void onFailure() {
        boolean wasTrial = trialInFlight;
        trialInFlight = false;
        failures++;

        if (wasTrial || failures >= threshold) {
            openUntil = clock.instant().plus(openDuration);
        }
    }

    /** The call ended without telling anything about the replica's health (it was busy). */
    public synchronized void release() {
        trialInFlight = false;
    }

    public synchronized State state() {
        if (openUntil == null) {
            return State.CLOSED;
        }

        return clock.instant().isBefore(openUntil) ? State.OPEN : State.HALF_OPEN;
    }

    /** How long the circuit stays open, zero when calls may go out. */
    public synchronized Duration remainingOpen() {
        if (openUntil == null) {
            return Duration.ZERO;
        }

        Duration remaining = Duration.between(clock.instant(), openUntil);

        return remaining.isNegative() ? Duration.ZERO : remaining;
    }
}
