// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.model;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * An immutable view of a contact handed to other features (templates, sequences, campaigns).
 *
 * @param attributes the contact's custom attributes (read-only)
 */
public record ContactSnapshot(
        UUID id,
        UUID workspaceId,
        String email,
        String externalId,
        boolean subscribed,
        ContactStatus status,
        Map<String, Object> attributes,
        Instant createdAt,
        Instant updatedAt) {

    public ContactSnapshot {
        attributes =
                attributes == null
                        ? Map.of()
                        : Collections.unmodifiableMap(new LinkedHashMap<>(attributes));
    }

    /** Omits personal data so snapshots can be logged safely. */
    @Override
    public String toString() {
        return "ContactSnapshot[id=" + id + ", status=" + status + "]";
    }

    /** Whether marketing email may be sent: subscribed and active (suppression is separate). */
    public boolean reachable() {
        return subscribed && status == ContactStatus.ACTIVE;
    }
}
