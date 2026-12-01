// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Outcome of one test copy; provider error details are never included. */
@Schema(description = "Outcome of one test copy")
public record CampaignTestResultResponse(
        String email,
        @Schema(description = "The existing contact the copy was rendered for, or null")
                @Nullable UUID contactId,
        @Schema(description = "The queued message, for existing contacts") @Nullable UUID messageId,
        @Schema(
                        description =
                                "QUEUED or SUPPRESSED (existing contact), SENT (address without a"
                                        + " contact, sent right away) or FAILED")
                String status,
        @Schema(description = "Stable error code when the copy failed")
                @Nullable String errorCode) {}
