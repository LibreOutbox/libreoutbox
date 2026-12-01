// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.policy;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.sequences.model.Reentry;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ReentryPolicyTest {
    @ParameterizedTest
    @CsvSource({
        "ONCE, false, false, true",
        "ONCE, true, false, false",
        "AFTER_COMPLETION, true, false, true",
        "AFTER_COMPLETION, true, true, false",
        "CONCURRENT, true, true, true"
    })
    void given_history_when_permits_then_policyDecides(
            Reentry reentry, boolean anyRun, boolean openRun, boolean expected) {
        // GIVEN
        // WHEN
        boolean permitted = ReentryPolicy.permits(reentry, () -> anyRun, () -> openRun);

        // THEN
        assertThat(permitted).isEqualTo(expected);
    }
}
