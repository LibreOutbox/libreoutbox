// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.model;

import java.util.UUID;

/**
 * Identifies a contact by its id, its email address or its external id. Exactly one of {@code id},
 * {@code email} and {@code externalId} is set, except that {@code email} and {@code externalId} may
 * be combined to find or create a contact with both. Contacts can only be created when an email
 * address is given.
 */
public record ContactReference(UUID id, String email, String externalId) {

    public static ContactReference byId(UUID id) {
        return new ContactReference(id, null, null);
    }

    public static ContactReference byEmail(String email) {
        return new ContactReference(null, email, null);
    }

    public static ContactReference byExternalId(String externalId) {
        return new ContactReference(null, null, externalId);
    }

    @Override
    public String toString() {
        return "ContactReference[id=" + id + "]";
    }
}
