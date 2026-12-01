// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/** Validator of {@link ContactEmail}; surrounding whitespace is ignored (it is trimmed later). */
public class ContactEmailValidator implements ConstraintValidator<ContactEmail, String> {
    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        return value == null || EmailRules.isValid(value.trim());
    }
}
