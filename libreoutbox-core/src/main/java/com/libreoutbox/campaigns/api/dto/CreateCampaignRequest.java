// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.api.dto;

import com.libreoutbox.common.validation.BoundedJson;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;

/** Creates a draft campaign. */
@Schema(description = "A new draft campaign")
public record CreateCampaignRequest(
        @Schema(example = "November newsletter") @NotBlank @Size(max = 200) String name,
        @Schema(description = "A published MARKETING template") @NotNull UUID templateId,
        @Schema(description = "The audience to send to") @NotNull UUID audienceId,
        @Schema(description = "The provider to send through; null for the workspace default")
                UUID providerId,
        @Schema(description = "The data variables ({{data.*}})") @BoundedJson
                Map<String, Object> data,
        @Schema(description = "Pacing; the server default when omitted", example = "60")
                @Min(1)
                @Max(600000)
                Integer maxSendsPerMinute,
        @Valid CampaignGuardrailsRequest guardrails) {}
