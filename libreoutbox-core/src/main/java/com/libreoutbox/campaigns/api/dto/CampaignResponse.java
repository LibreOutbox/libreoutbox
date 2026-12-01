// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.api.dto;

import com.libreoutbox.campaigns.model.CampaignPauseReason;
import com.libreoutbox.campaigns.model.CampaignStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A campaign. */
@Schema(description = "A campaign")
public record CampaignResponse(
        UUID id,
        String name,
        CampaignStatus status,
        @Schema(description = "Why the campaign is paused, while it is")
                @Nullable CampaignPauseReason pauseReason,
        UUID templateId,
        String templateKey,
        @Schema(description = "The template revision pinned at launch")
                @Nullable UUID templateRevisionId,
        UUID audienceId,
        @Schema(description = "null: the workspace default provider") @Nullable UUID providerId,
        Map<String, Object> data,
        int maxSendsPerMinute,
        CampaignGuardrailsResponse guardrails,
        @Nullable Instant scheduledAt,
        @Nullable Instant startedAt,
        @Nullable Instant completedAt,
        @Schema(description = "The eligible recipients confirmed at launch")
                @Nullable Long expectedRecipients,
        @Schema(description = "Recipients captured so far") long capturedRecipients,
        @Schema(description = "Whether every recipient has been captured") boolean audienceCaptured,
        @Nullable UUID createdBy,
        Instant createdAt,
        Instant updatedAt) {}
