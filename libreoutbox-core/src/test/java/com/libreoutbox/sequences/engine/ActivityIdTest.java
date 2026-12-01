// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.libreoutbox.sequences.engine.ActivityId.Part;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class ActivityIdTest {
    @ParameterizedTest
    @EnumSource(Part.class)
    void given_stepKeyWithSeparators_when_parse_then_roundTrips(Part part) {
        // GIVEN
        String id = ActivityId.of("wait_for-it_9", part);

        // WHEN
        ActivityId parsed = ActivityId.parse(id);

        // THEN
        assertThat(parsed).isEqualTo(new ActivityId("wait_for-it_9", part));
    }

    @ParameterizedTest
    @ValueSource(strings = {"journey", "start", "step_wait.unknown", "flow_1_step_a"})
    void given_foreignElement_when_parse_then_rejected(String id) {
        // WHEN
        // THEN
        assertThatThrownBy(() -> ActivityId.parse(id)).isInstanceOf(IllegalArgumentException.class);
    }
}
