// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.api.dto;

import com.libreoutbox.campaigns.model.RecipientSkipReason;
import com.libreoutbox.campaigns.model.RecipientStatus;
import com.libreoutbox.messaging.model.MessageDeliveryState;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A captured recipient of a campaign. */
@Schema(description = "A captured recipient of a campaign")
public record CampaignRecipientResponse(
        UUID id,
        @Schema(description = "null after the contact was erased") @Nullable UUID contactId,
        @Schema(description = "The contact's current address; null after erasure")
                @Nullable String email,
        RecipientStatus status,
        @Nullable RecipientSkipReason skipReason,
        @Nullable UUID messageId,
        @Schema(
                        description =
                                "How far the recipient's email got: its sending status, then the"
                                        + " most telling delivery feedback or engagement; null"
                                        + " while no message exists")
                @Nullable MessageDeliveryState messageStatus,
        @Nullable Instant queuedAt,
        Instant createdAt) {}
