// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events.api.dto;

import com.libreoutbox.common.validation.BoundedJson;
import com.libreoutbox.events.validation.EventNames;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Map;

/** Reports an event of a contact. */
@Schema(description = "An event of a contact")
public record TrackEventRequest(
        @Schema(example = "order.completed")
                @NotBlank
                @Pattern(regexp = EventNames.PATTERN, message = EventNames.MESSAGE)
                String name,
        @Schema(
                        description =
                                "Idempotency key: an event with the same eventId is stored once",
                        example = "evt-1")
                @Size(max = 200)
                @Pattern(regexp = "\\p{Graph}+", message = "must not contain spaces")
                String eventId,
        @NotNull @Valid EventContactRequest contact,
        @Schema(
                        description = "Correlates the event with waiting sequence runs",
                        example = "order-7")
                @Size(max = 200)
                String correlationKey,
        @Schema(example = "{\"total\": 42}") @BoundedJson Map<String, Object> data,
        @Schema(description = "When the event happened; defaults to now") Instant occurredAt) {}
