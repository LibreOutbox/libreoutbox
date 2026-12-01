// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** Auto-pause thresholds; null fields keep the current (or default) value. */
@Schema(description = "Auto-pause thresholds; null fields keep the current or default value")
public record CampaignGuardrailsRequest(
        @Schema(
                        description = "Pause when hard bounces per submitted message exceed it",
                        example = "0.05")
                @DecimalMin("0")
                @DecimalMax("1")
                Double maxHardBounceRate,
        @Schema(
                        description = "Pause when complaints per submitted message exceed it",
                        example = "0.003")
                @DecimalMin("0")
                @DecimalMax("1")
                Double maxComplaintRate,
        @Schema(description = "Submitted messages before the rates are checked", example = "100")
                @Min(1)
                @Max(1_000_000)
                Integer minimumSubmitted) {}
