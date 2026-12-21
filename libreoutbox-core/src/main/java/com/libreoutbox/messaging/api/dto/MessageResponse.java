// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api.dto;

import com.libreoutbox.messaging.model.MessageOrigin;
import com.libreoutbox.messaging.model.MessageStatus;
import com.libreoutbox.messaging.model.TrackingMode;
import com.libreoutbox.templates.model.TemplateCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Message metadata; email bodies are never returned. */
@Schema(description = "A message (without its content)")
public record MessageResponse(
        UUID id,
        MessageStatus status,
        @Schema(description = "Why the message failed, was suppressed or is being retried")
                @Nullable String errorCode,
        @Schema(description = "Null after the contact was erased") @Nullable UUID contactId,
        @Schema(description = "Null after the contact was erased") @Nullable String recipient,
        String template,
        @Nullable UUID templateId,
        @Nullable UUID templateRevisionId,
        TemplateCategory category,
        @Schema(description = "Null after the contact was erased") @Nullable String subject,
        MessageOrigin origin,
        @Nullable String originRef,
        @Nullable UUID campaignId,
        @Nullable UUID providerId,
        @Nullable String idempotencyKey,
        @Schema(
                        description =
                                "Deadline for handing the message to a provider; a message still"
                                        + " queued then is cancelled with MESSAGE_EXPIRED. Null"
                                        + " without a deadline")
                @Nullable Instant expiresAt,
        int attempts,
        @Nullable Instant nextAttemptAt,
        @Nullable String providerMessageId,
        @Nullable Instant sentAt,
        @Nullable Instant firstOpenedAt,
        @Nullable Instant firstClickedAt,
        @Schema(
                        description =
                                "How opens are tracked: NONE, LIBREOUTBOX (open pixel) or PROVIDER"
                                        + " (the provider's reported opens)")
                TrackingMode openTracking,
        @Schema(
                        description =
                                "How clicks are tracked: NONE, LIBREOUTBOX (rewritten links) or"
                                        + " PROVIDER (the provider's reported clicks)")
                TrackingMode clickTracking,
        Instant createdAt,
        Instant updatedAt) {}
