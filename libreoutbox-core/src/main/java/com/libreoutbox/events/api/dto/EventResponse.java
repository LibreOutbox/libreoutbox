// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A stored event. */
@Schema(description = "A stored event")
public record EventResponse(
        UUID id,
        String eventId,
        String name,
        @Nullable UUID contactId,
        @Schema(
                        description =
                                "The contact's current address; null without a contact or after erasure")
                @Nullable String contactEmail,
        @Nullable String correlationKey,
        Map<String, Object> data,
        Instant occurredAt,
        Instant createdAt) {}
