// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class CircuitBreakerTest {
    private final MutableClock clock = new MutableClock();
    private final CircuitBreaker breaker = new CircuitBreaker(3, Duration.ofSeconds(30), clock);

    @Test
    void given_failuresBelowThreshold_when_tryAcquire_then_callsStillGoOut() {
        // GIVEN
        breaker.onFailure();
        breaker.onFailure();

        // WHEN
        boolean allowed = breaker.tryAcquire();

        // THEN
        assertThat(allowed).isTrue();
        assertThat(breaker.state()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(breaker.remainingOpen()).isZero();
    }

    @Test
    void given_thresholdReached_when_tryAcquire_then_callsAreRejectedUntilTheCircuitHalfOpens() {
        // GIVEN
        breaker.onFailure();
        breaker.onFailure();
        breaker.onFailure();

        // WHEN
        boolean whileOpen = breaker.tryAcquire();
        clock.advance(Duration.ofSeconds(31));
        boolean trial = breaker.tryAcquire();
        boolean secondTrial = breaker.tryAcquire();

        // THEN
        assertThat(whileOpen).isFalse();
        assertThat(trial).isTrue();
        assertThat(secondTrial).isFalse();
        assertThat(breaker.state()).isEqualTo(CircuitBreaker.State.HALF_OPEN);
    }

    @Test
    void given_failedTrial_when_onFailure_then_theCircuitOpensAgain() {
        // GIVEN
        breaker.onFailure();
        breaker.onFailure();
        breaker.onFailure();
        clock.advance(Duration.ofSeconds(31));
        breaker.tryAcquire();

        // WHEN
        breaker.onFailure();

        // THEN
        assertThat(breaker.state()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(breaker.remainingOpen()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void given_successfulTrial_when_onSuccess_then_theCircuitCloses() {
        // GIVEN
        breaker.onFailure();
        breaker.onFailure();
        breaker.onFailure();
        clock.advance(Duration.ofSeconds(31));
        breaker.tryAcquire();

        // WHEN
        breaker.onSuccess();

        // THEN
        assertThat(breaker.state()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(breaker.tryAcquire()).isTrue();
    }

    @Test
    void given_releasedTrial_when_tryAcquire_then_anotherTrialMayGoOut() {
        // GIVEN
        breaker.onFailure();
        breaker.onFailure();
        breaker.onFailure();
        clock.advance(Duration.ofSeconds(31));
        breaker.tryAcquire();

        // WHEN
        breaker.release();

        // THEN
        assertThat(breaker.tryAcquire()).isTrue();
    }
}
