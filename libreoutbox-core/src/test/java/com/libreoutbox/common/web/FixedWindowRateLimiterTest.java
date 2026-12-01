// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class FixedWindowRateLimiterTest {
    private final AtomicReference<Instant> now =
            new AtomicReference<>(Instant.parse("2026-11-28T10:00:10Z"));
    private final Clock clock =
            new Clock() {
                @Override
                public ZoneOffset getZone() {
                    return ZoneOffset.UTC;
                }

                @Override
                public Clock withZone(ZoneId zone) {
                    return this;
                }

                @Override
                public Instant instant() {
                    return now.get();
                }
            };

    @Test
    void given_limitReached_when_tryAcquire_then_refusedUntilTheNextWindow() {
        // GIVEN
        var limiter = new FixedWindowRateLimiter(2, Duration.ofMinutes(1), 10, clock);
        limiter.tryAcquire("a");
        limiter.tryAcquire("a");

        // WHEN
        boolean third = limiter.tryAcquire("a");

        // THEN
        assertThat(third).isFalse();
        assertThat(limiter.tryAcquire("b")).isTrue();
        assertThat(limiter.retryAfterSeconds()).isEqualTo(50);
        now.set(Instant.parse("2026-11-28T10:01:00Z"));
        assertThat(limiter.tryAcquire("a")).isTrue();
    }

    @Test
    void given_tooManyKeys_when_tryAcquire_then_newKeysAreRefused() {
        // GIVEN
        var limiter = new FixedWindowRateLimiter(5, Duration.ofMinutes(1), 1, clock);
        limiter.tryAcquire("a");

        // WHEN
        boolean other = limiter.tryAcquire("b");

        // THEN
        assertThat(other).isFalse();
        assertThat(limiter.tryAcquire("a")).isTrue();
    }

    @Test
    void given_invalidSettings_when_constructing_then_rejected() {
        // GIVEN
        // WHEN
        // THEN
        assertThatThrownBy(() -> new FixedWindowRateLimiter(0, Duration.ofMinutes(1), 1, clock))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
