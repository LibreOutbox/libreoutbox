// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.api.dto;

import com.libreoutbox.sequences.model.RunStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A sequence run with its step history. */
@Schema(description = "A sequence run with its steps")
public record RunResponse(
        UUID id,
        UUID sequenceId,
        @Schema(description = "The sequence version the run executes") int version,
        @Schema(description = "Null after the contact was erased") @Nullable UUID contactId,
        RunStatus status,
        @Nullable String currentStep,
        @Schema(description = "When the run continues (delay end or wait timeout)")
                @Nullable Instant wakeAt,
        @Schema(description = "The event a WAITING run waits for") @Nullable String waitingFor,
        Instant startedAt,
        @Nullable Instant endedAt,
        @Nullable Instant expiresAt,
        @Nullable String exitReason,
        List<RunStepResponse> steps) {}
