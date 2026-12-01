// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import java.time.Instant;
import java.util.Objects;

/**
 * One normalized provider event. It never contains addresses or free-text provider reasons, which
 * may contain personal data.
 *
 * @param eventId a stable identifier that is identical when the provider delivers the same event
 *     again (a hash of the canonical event when the provider assigns none); at most 128 characters
 * @param type what happened
 * @param bounceType the severity for {@link FeedbackType#BOUNCED}, otherwise {@code null}
 * @param providerMessageId the provider's message id as returned on submission, or {@code null}
 * @param reference LibreOutbox's message reference echoed by the provider (see {@link
 *     OutboundEmail#reference()}), or {@code null}
 * @param occurredAt when it happened, or {@code null} when the provider does not say
 * @param url the clicked link for {@link FeedbackType#CLICKED}, otherwise {@code null}
 * @param automated whether the event was caused by a machine, such as a privacy proxy preloading
 *     images
 * @param providerEvent the provider's own event name, for the timeline (at most 50 characters)
 */
public record FeedbackEvent(
        String eventId,
        FeedbackType type,
        BounceType bounceType,
        String providerMessageId,
        String reference,
        Instant occurredAt,
        String url,
        boolean automated,
        String providerEvent) {
    public static final int MAX_EVENT_ID_LENGTH = 128;

    public FeedbackEvent {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(type, "type");

        if (eventId.isBlank() || eventId.length() > MAX_EVENT_ID_LENGTH) {
            throw new IllegalArgumentException("Invalid event id");
        }

        if ((type == FeedbackType.BOUNCED) != (bounceType != null)) {
            throw new IllegalArgumentException("bounceType is required for bounces only");
        }
    }
}
