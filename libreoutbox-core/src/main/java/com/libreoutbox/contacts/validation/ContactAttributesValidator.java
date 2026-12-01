// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.Map;

/** Validator of {@link ContactAttributes}. */
public class ContactAttributesValidator
        implements ConstraintValidator<ContactAttributes, Map<String, ?>> {
    @Override
    public boolean isValid(Map<String, ?> value, ConstraintValidatorContext context) {
        String violation = AttributeRules.violation(value);

        if (violation == null) {
            return true;
        }

        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(violation).addConstraintViolation();

        return false;
    }
}
