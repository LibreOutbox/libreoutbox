// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.api.dto;

import com.libreoutbox.sequences.model.SequenceDefinition;
import com.libreoutbox.sequences.model.SequenceStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A sequence with its draft definition and publication state. */
@Schema(description = "A sequence")
public record SequenceResponse(
        UUID id,
        String key,
        String name,
        @Nullable String description,
        SequenceStatus status,
        @Schema(description = "The draft definition") SequenceDefinition definition,
        @Schema(description = "Published version number, or null when never published")
                @Nullable Integer publishedVersion,
        @Schema(description = "Whether the draft differs from the published version")
                boolean hasUnpublishedChanges,
        @Schema(description = "Next fire time of a SCHEDULE trigger, or null")
                @Nullable Instant nextScheduledAt,
        Instant createdAt,
        Instant updatedAt) {}
