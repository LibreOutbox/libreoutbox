// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events.model;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * An event was stored. Published inside the storing transaction (once per event; idempotent retries
 * publish nothing), so the sequence engine can join it or listen after commit with
 * {@code @TransactionalEventListener}.
 *
 * @param eventId the client's idempotency key (or a generated one)
 * @param eventUuid the id of the stored event
 * @param contactId the contact, or {@code null} for workspace-level system events
 */
public record EventRecorded(
        UUID workspaceId,
        String eventId,
        UUID eventUuid,
        String name,
        UUID contactId,
        String correlationKey,
        Map<String, Object> data,
        Instant occurredAt) {

    public EventRecorded {
        data = Collections.unmodifiableMap(new LinkedHashMap<>(data));
    }

    /** Omits the event data, which may contain personal data. */
    @Override
    public String toString() {
        return "EventRecorded[workspaceId="
                + workspaceId
                + ", eventUuid="
                + eventUuid
                + ", name="
                + name
                + "]";
    }
}
