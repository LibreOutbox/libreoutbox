// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.api.dto;

import com.libreoutbox.sequences.model.StepOutcome;
import com.libreoutbox.sequences.model.StepType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;

/** How often runs reached a step, by outcome. */
@Schema(description = "Step outcome counts of a sequence")
public record StepStatsResponse(
        String step,
        StepType type,
        @Schema(description = "History entries of the step (all outcomes)") long total,
        Map<StepOutcome, Long> outcomes) {}
