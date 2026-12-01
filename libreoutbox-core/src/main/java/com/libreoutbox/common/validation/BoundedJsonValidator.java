// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.validation;

import com.libreoutbox.common.json.JsonLimits;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.Map;

/** Validator of {@link BoundedJson}. */
public class BoundedJsonValidator implements ConstraintValidator<BoundedJson, Map<String, ?>> {
    @Override
    public boolean isValid(Map<String, ?> value, ConstraintValidatorContext context) {
        String violation = JsonLimits.violation(value);

        if (violation == null) {
            return true;
        }

        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(violation).addConstraintViolation();

        return false;
    }
}
