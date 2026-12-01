// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.common.validation.IsoDurationValidator.Durations;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ValidatorsTest {

    @ParameterizedTest
    @ValueSource(strings = {"P1D", "PT30M", "PT0.5S", "P2DT3H"})
    void given_positiveDuration_when_validated_then_valid(String value) {
        // WHEN
        boolean valid = new IsoDurationValidator().isValid(value, null);

        // THEN
        assertThat(valid).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "1d", "PT0S", "-PT1M", "P1Y", "tomorrow"})
    void given_invalidOrNonPositiveDuration_when_validated_then_invalid(String value) {
        // WHEN
        boolean valid = new IsoDurationValidator().isValid(value, null);

        // THEN
        assertThat(valid).isFalse();
    }

    @Test
    void given_null_when_validatingDurationAndZone_then_validBecauseOptional() {
        // WHEN
        boolean duration = new IsoDurationValidator().isValid(null, null);
        boolean zone = new TimeZoneIdValidator().isValid(null, null);

        // THEN
        assertThat(duration).isTrue();
        assertThat(zone).isTrue();
        assertThat(Durations.parsePositive("PT2H")).isEqualTo(Duration.ofHours(2));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Europe/Sofia", "UTC", "America/New_York"})
    void given_regionZone_when_validated_then_valid(String zone) {
        // WHEN
        boolean valid = new TimeZoneIdValidator().isValid(zone, null);

        // THEN
        assertThat(valid).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Mars/Olympus", "+02:00", "", "europe/sofia"})
    void given_unknownZone_when_validated_then_invalid(String zone) {
        // WHEN
        boolean valid = new TimeZoneIdValidator().isValid(zone, null);

        // THEN
        assertThat(valid).isFalse();
    }

    @Test
    void given_mixedCaseEmail_when_normalized_then_trimmedAndLowercase() {
        // WHEN
        String normalized = EmailAddresses.normalize("  Ada@Example.COM ");

        // THEN
        assertThat(normalized).isEqualTo("ada@example.com");
        assertThat(EmailAddresses.normalize(null)).isNull();
    }
}
