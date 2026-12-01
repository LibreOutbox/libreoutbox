// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.api.dto;

import com.libreoutbox.sequences.model.StepOutcome;
import com.libreoutbox.sequences.model.StepType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** One entry of a run's step history. */
@Schema(description = "A step history entry of a run")
public record RunStepResponse(
        @Schema(example = "welcome") String step,
        StepType type,
        StepOutcome outcome,
        @Schema(description = "Message id, error code or wake-up time", example = "message 0193…")
                @Nullable String detail,
        Instant at) {}
