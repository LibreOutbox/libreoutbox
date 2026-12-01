// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.api.dto;

import com.libreoutbox.sequences.model.RunStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;

/** Run and step statistics of a sequence over all its versions. */
@Schema(description = "Statistics of a sequence")
public record SequenceStatsResponse(
        long totalRuns,
        @Schema(description = "Runs by status; every status is present") Map<RunStatus, Long> runs,
        @Schema(description = "Steps by key, in key order") List<StepStatsResponse> steps) {}
