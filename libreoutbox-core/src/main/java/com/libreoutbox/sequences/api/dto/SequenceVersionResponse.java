// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.api.dto;

import com.libreoutbox.sequences.model.SequenceDefinition;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A published version of a sequence. */
@Schema(description = "A published sequence version")
public record SequenceVersionResponse(
        UUID id,
        int version,
        SequenceDefinition definition,
        @Schema(description = "The user who published it, or null") @Nullable UUID publishedBy,
        Instant createdAt) {}
