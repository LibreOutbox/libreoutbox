// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RetryPolicyTest {

    @ParameterizedTest
    @CsvSource({"1, 10", "2, 20", "3, 40", "6, 320", "9, 2560", "10, 3600", "30, 3600", "0, 5"})
    void given_failedAttempts_when_backoff_then_exponentialUpToOneHour(int attempts, long seconds) {
        // GIVEN
        RetryPolicy policy = new RetryPolicy(() -> 0.0);

        // WHEN
        Duration backoff = policy.backoff(attempts);

        // THEN
        assertThat(backoff).isEqualTo(Duration.ofSeconds(seconds));
    }

    @ParameterizedTest
    @CsvSource({"1, 12000", "10, 4320000"})
    void given_maximumJitter_when_backoff_then_atMostTwentyPercentLonger(
            int attempts, long millis) {
        // GIVEN
        RetryPolicy policy = new RetryPolicy(() -> 0.999_999);

        // WHEN
        Duration backoff = policy.backoff(attempts);

        // THEN
        assertThat(backoff.toMillis()).isLessThanOrEqualTo(millis).isGreaterThan(millis * 9 / 10);
    }
}
