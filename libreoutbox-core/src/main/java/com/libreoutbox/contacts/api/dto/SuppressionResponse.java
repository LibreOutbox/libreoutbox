// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.api.dto;

import com.libreoutbox.contacts.model.SuppressionReason;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/** A suppressed address. */
@Schema(description = "A suppressed address")
public record SuppressionResponse(
        UUID id,
        @Schema(example = "ada@example.com") String email,
        SuppressionReason reason,
        @Schema(description = "Soft bounces counted for the address") int softBounceCount,
        Instant suppressedAt,
        Instant createdAt,
        Instant updatedAt) {}
