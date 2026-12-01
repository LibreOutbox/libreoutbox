// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.api.dto;

import com.libreoutbox.sequences.model.RunStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A sequence run without its step history. */
@Schema(description = "A sequence run")
public record RunSummaryResponse(
        UUID id,
        UUID sequenceId,
        @Schema(description = "The sequence version the run executes") int version,
        @Schema(description = "Null after the contact was erased") @Nullable UUID contactId,
        @Schema(description = "The contact's current address; null after the contact was erased")
                @Nullable String contactEmail,
        RunStatus status,
        @Nullable String currentStep,
        @Schema(description = "When the run continues (delay end or wait timeout)")
                @Nullable Instant wakeAt,
        Instant startedAt,
        @Nullable Instant endedAt,
        @Nullable String exitReason) {}
