// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.api.dto;

import com.libreoutbox.contacts.model.ContactStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A contact. */
@Schema(description = "A contact")
public record ContactResponse(
        UUID id,
        @Schema(description = "Normalized (lower-case) email address", example = "ada@example.com")
                String email,
        @Schema(description = "Id in the client's own system", example = "user-42")
                @Nullable String externalId,
        @Schema(description = "Whether the contact accepts marketing email") boolean subscribed,
        ContactStatus status,
        @Schema(description = "Custom attributes", example = "{\"firstName\": \"Ada\"}")
                Map<String, Object> attributes,
        Instant createdAt,
        Instant updatedAt) {}
