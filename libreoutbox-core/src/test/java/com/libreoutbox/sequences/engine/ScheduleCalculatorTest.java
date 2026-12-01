// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ScheduleCalculatorTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");

    @Test
    void given_dailyCronInZone_when_next_then_firesAtLocalTime() {
        // GIVEN
        String cron = "0 0 9 * * *";

        // WHEN
        Instant next = ScheduleCalculator.next(cron, "Europe/Sofia", NOW).orElseThrow();

        // THEN
        assertThat(next).isEqualTo(Instant.parse("2026-11-29T07:00:00Z"));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "0 0 9 * * *|UTC|",
                "0 */15 * * * *|UTC|",
                "0 */5 * * * *|UTC|every 15 minutes",
                "0 0,1 3 * * *|UTC|every 15 minutes",
                "0 0 0 30 2 *|UTC|never fires",
                "0 0 9 * *|UTC|six-field",
                "0 0 9 * * *|Nowhere/City|six-field"
            })
    void given_schedule_when_problem_then_describedOrNull(
            String cron, String zone, String expected) {
        // GIVEN
        // WHEN
        String problem = ScheduleCalculator.problem(cron, zone, NOW);

        // THEN
        if (expected == null) {
            assertThat(problem).isNull();
        } else {
            assertThat(problem).contains(expected);
        }
    }
}
