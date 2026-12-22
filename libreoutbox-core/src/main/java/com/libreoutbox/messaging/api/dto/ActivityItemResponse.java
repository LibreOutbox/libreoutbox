// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One entry of a contact's activity timeline. */
@Schema(description = "An entry of a contact's activity timeline")
public record ActivityItemResponse(
        @Schema(
                        description =
                                "message, message_event or event (more types may be added, such as"
                                        + " sequence_run)")
                String type,
        UUID id,
        Instant occurredAt,
        @Schema(description = "Template key, message event type or event name") String title,
        @Schema(description = "Type-specific fields") Map<String, Object> details,
        @Schema(
                        description =
                                "The message the entry relates to (message and message_event"
                                        + " entries, and contact.unsubscribed events with a known"
                                        + " message); link to GET /v1/messages/{id}/preview. Null"
                                        + " for other entries")
                @Nullable UUID messageId,
        @Schema(description = "Template key of the related message; null without one")
                @Nullable String templateKey,
        @Schema(
                        description =
                                "Subject of the related message; null without one, before it was"
                                        + " rendered or after the contact was erased")
                @Nullable String subject) {}
