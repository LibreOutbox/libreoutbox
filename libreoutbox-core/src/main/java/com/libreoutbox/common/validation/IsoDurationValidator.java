// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.time.Duration;
import java.time.format.DateTimeParseException;

/** Validator of {@link IsoDuration}. */
public class IsoDurationValidator implements ConstraintValidator<IsoDuration, String> {
    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        return value == null || Durations.parsePositive(value) != null;
    }

    /** Parsing shared with the sequence validator. */
    public static final class Durations {
        private Durations() {}

        /**
         * Parses a positive duration; returns {@code null} when the value is invalid or not
         * positive.
         */
        public static Duration parsePositive(String value) {
            if (value == null || value.isBlank()) {
                return null;
            }

            try {
                Duration duration = Duration.parse(value);

                return duration.isPositive() ? duration : null;
            } catch (DateTimeParseException exception) {
                return null;
            }
        }
    }
}
