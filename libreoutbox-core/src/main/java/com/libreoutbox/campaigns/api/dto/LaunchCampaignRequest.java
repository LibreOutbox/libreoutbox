// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.Instant;

/** Launches a draft campaign. */
@Schema(description = "Launches a draft campaign")
public record LaunchCampaignRequest(
        @Schema(description = "When to start; now when omitted or in the past") Instant scheduledAt,
        @Schema(
                        description =
                                "The eligible recipients the caller reviewed; the launch fails"
                                        + " with PRECONDITION_FAILED when the current estimate"
                                        + " differs",
                        example = "1250")
                @NotNull
                @PositiveOrZero
                Long expectedRecipients) {}
