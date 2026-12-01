// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.validation;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.validation.EmailAddresses;
import com.libreoutbox.contacts.model.ContactReference;

/**
 * Validates and normalizes {@link ContactReference}s passed by other features, which may come
 * straight from client input. Errors are reported on the {@code contact} field.
 */
public final class ContactReferences {
    private static final String FIELD = "contact";

    private ContactReferences() {}

    /** Returns the reference with a normalized email address, or fails with a field error. */
    public static ContactReference validate(ContactReference reference) {
        if (reference == null
                || (reference.id() == null
                        && reference.email() == null
                        && reference.externalId() == null)) {
            throw ApiException.invalidField(
                    FIELD, "REQUIRED", "identify the contact by id, email or externalId");
        }

        if (reference.id() != null
                && (reference.email() != null || reference.externalId() != null)) {
            throw ApiException.invalidField(
                    FIELD, "INVALID", "an id cannot be combined with email or externalId");
        }

        String email = EmailAddresses.normalize(reference.email());

        if (email != null && !EmailRules.isValid(email)) {
            throw ApiException.invalidField(FIELD + ".email", "INVALID", EmailRules.MESSAGE);
        }

        if (reference.externalId() != null && !ExternalIds.isValid(reference.externalId())) {
            throw ApiException.invalidField(FIELD + ".externalId", "INVALID", ExternalIds.MESSAGE);
        }

        return new ContactReference(reference.id(), email, reference.externalId());
    }
}
