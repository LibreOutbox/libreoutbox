// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A partial revision without its content. */
@Schema(description = "A partial revision (summary)")
public record PartialRevisionSummaryResponse(
        UUID id,
        int revision,
        String contentHash,
        @Schema(description = "User who saved it") @Nullable UUID createdBy,
        Instant createdAt) {}
