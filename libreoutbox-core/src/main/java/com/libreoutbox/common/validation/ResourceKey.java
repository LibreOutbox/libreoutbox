// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.constraints.Pattern;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A stable, URL-safe key chosen by users for templates, sequences, audiences and webhook endpoints:
 * lowercase letters, digits, dots, dashes and underscores, starting with a letter or digit.
 */
@Pattern(
        regexp = ResourceKey.PATTERN,
        message = "must be 1-100 lowercase letters, digits, '.', '-' or '_'")
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = {})
public @interface ResourceKey {
    String PATTERN = "[a-z0-9][a-z0-9._-]{0,99}";

    String message() default "is not a valid key";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
