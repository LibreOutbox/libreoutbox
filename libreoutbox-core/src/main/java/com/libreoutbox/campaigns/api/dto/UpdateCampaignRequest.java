// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.api.dto;

import com.libreoutbox.common.validation.BoundedJson;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;

/**
 * Partial update of a draft or scheduled campaign; null fields are left unchanged. A scheduled
 * campaign returns to draft and must be launched again.
 */
@Schema(description = "Partial update of a draft or scheduled campaign")
public record UpdateCampaignRequest(
        @Size(min = 1, max = 200) @Pattern(regexp = ".*\\S.*", message = "must not be blank")
                String name,
        @Schema(description = "A published MARKETING template") UUID templateId,
        UUID audienceId,
        @Schema(description = "The provider to send through") UUID providerId,
        @Schema(description = "true sends through the workspace default provider again")
                Boolean useDefaultProvider,
        @Schema(description = "Replaces the data variables") @BoundedJson Map<String, Object> data,
        @Min(1) @Max(600000) Integer maxSendsPerMinute,
        @Valid CampaignGuardrailsRequest guardrails) {}
