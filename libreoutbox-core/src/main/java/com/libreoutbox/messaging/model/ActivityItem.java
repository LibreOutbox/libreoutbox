// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One entry of a contact's activity timeline.
 *
 * @param type the kind of entry, such as {@code message}, {@code message_event} or {@code event}
 *     (other features add their own, for example {@code sequence_run})
 * @param id the id of the underlying record
 * @param occurredAt when it happened (the timeline is ordered by it, newest first)
 * @param title a short label: a template key, an event type or an event name
 * @param details type-specific fields (never email bodies)
 * @param message the message the entry relates to, or {@code null}
 */
public record ActivityItem(
        String type,
        UUID id,
        Instant occurredAt,
        String title,
        Map<String, Object> details,
        @Nullable MessageLink message) {

    public ActivityItem {
        details = Collections.unmodifiableMap(new LinkedHashMap<>(details));
    }

    /** An entry that relates to no message. */
    public ActivityItem(
            String type, UUID id, Instant occurredAt, String title, Map<String, Object> details) {
        this(type, id, occurredAt, title, details, null);
    }

    /**
     * The message an activity entry relates to, so clients can link to its preview.
     *
     * @param messageId the message
     * @param templateKey the key of its template
     * @param subject its subject, or {@code null} before rendering or after erasure
     */
    public record MessageLink(UUID messageId, String templateKey, @Nullable String subject) {}
}
