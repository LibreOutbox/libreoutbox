// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DeliveryLaneTest {
    private static final Instant NOW = Instant.parse("2026-12-30T10:00:00Z");

    @ParameterizedTest
    @CsvSource({
        "500, 0, 200, 100",
        "500, 40, 120, 100",
        "10, 0, 200, 2",
        "10, 1, 100, 2",
        "3, 0, 334, 1",
        "1, 0, 1000, 1"
    })
    void given_laneAtItsLimit_when_refill_then_nothingUntilAClaimIsWorthwhile(
            int rate, int left, long waitMillis, int claimable) {
        // GIVEN
        DeliveryLane lane = lane(rate);
        lane.refill(NOW);
        lane.consume(rate - left);
        Instant next = lane.nextClaim(NOW);

        // WHEN
        int before = lane.refill(next.minusMillis(5));
        int then = lane.refill(next.plusMillis(1));

        // THEN
        assertThat(next).isBetween(NOW.plusMillis(waitMillis - 1), NOW.plusMillis(waitMillis + 1));
        assertThat(before).isZero();
        assertThat(then).isEqualTo(claimable);
    }

    @ParameterizedTest
    @CsvSource({"500, 200, 300", "500, 400, 100", "10, 3, 7", "1, 0, 1"})
    void given_enoughTokensLeft_when_nextClaim_then_claimableAtOnce(
            int rate, int used, int available) {
        // GIVEN
        DeliveryLane lane = lane(rate);
        lane.refill(NOW);
        lane.consume(used);

        // WHEN
        Instant next = lane.nextClaim(NOW);

        // THEN
        assertThat(next).isEqualTo(NOW);
        assertThat(lane.refill(NOW)).isEqualTo(available);
    }

    private static DeliveryLane lane(int rate) {
        return new DeliveryLane(UUID.randomUUID(), UUID.randomUUID(), rate, NOW);
    }
}
