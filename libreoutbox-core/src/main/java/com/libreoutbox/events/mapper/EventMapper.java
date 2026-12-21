// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events.mapper;

import com.libreoutbox.events.api.dto.EventAcceptedResponse;
import com.libreoutbox.events.api.dto.EventResponse;
import com.libreoutbox.events.entity.IncomingEvent;
import com.libreoutbox.events.model.EventRecorded;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** Maps stored events to API responses and in-process notifications. */
public final class EventMapper {
    private EventMapper() {}

    public static EventResponse toResponse(IncomingEvent event, @Nullable String contactEmail) {
        return new EventResponse(
                event.getId(),
                event.getEventId(),
                event.getName(),
                event.getContactId(),
                contactEmail,
                event.getCorrelationKey(),
                event.getData(),
                event.getOccurredAt(),
                event.getCreatedAt());
    }

    public static EventAcceptedResponse toAccepted(IncomingEvent event, boolean duplicate) {
        return new EventAcceptedResponse(
                event.getId(), event.getEventId(), event.getContactId(), duplicate);
    }

    /** Maps a stored (flushed or loaded) event, whose storage time is known. */
    public static EventRecorded toRecorded(IncomingEvent event) {
        return toRecorded(event, event.getCreatedAt());
    }

    /**
     * Maps an event saved without a flush: its creation timestamp is only generated when the insert
     * executes, so {@code savedNoLaterThan}, taken before saving, stands in for it until then. It
     * is never later than the stored time, so a window starting at it still includes every event
     * stored after this one.
     */
    public static EventRecorded toRecorded(IncomingEvent event, Instant savedNoLaterThan) {
        Instant storedAt = event.getCreatedAt() == null ? savedNoLaterThan : event.getCreatedAt();

        return new EventRecorded(
                event.getWorkspaceId(),
                event.getEventId(),
                event.getId(),
                event.getName(),
                event.getContactId(),
                event.getCorrelationKey(),
                event.getData(),
                event.getOccurredAt(),
                storedAt);
    }
}
