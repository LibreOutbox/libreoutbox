// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events.model;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * An event was stored. Published inside the storing transaction (once per event; idempotent retries
 * publish nothing), so the sequence engine can join it or listen after commit with
 * {@code @TransactionalEventListener}.
 *
 * @param eventId the client's idempotency key (or a generated one)
 * @param eventUuid the id of the stored event
 * @param contactId the contact, or {@code null} for workspace-level system events
 * @param storedAt when the event was stored (its {@code created_at}), or a time no later than that
 *     while its insert is still pending; never {@code null}
 */
public record EventRecorded(
        UUID workspaceId,
        String eventId,
        UUID eventUuid,
        String name,
        UUID contactId,
        String correlationKey,
        Map<String, Object> data,
        Instant occurredAt,
        Instant storedAt) {

    public EventRecorded {
        Objects.requireNonNull(storedAt, "storedAt");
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
