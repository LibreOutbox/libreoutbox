// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api.dto;

import com.libreoutbox.common.validation.BoundedJson;
import com.libreoutbox.common.validation.ResourceKey;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Sends a published template to one contact. */
@Schema(description = "A transactional email to send")
public record SendMessageRequest(
        @Schema(description = "Key of a published template", example = "welcome")
                @NotBlank
                @ResourceKey
                String template,
        @NotNull @Valid MessageRecipientRequest to,
        @Schema(description = "The {{data.*}} variables", example = "{\"orderId\": \"A-17\"}")
                @BoundedJson
                Map<String, Object> data,
        @Schema(
                        description =
                                "Repeating a request with the same key returns the original message;"
                                        + " reusing it with a different request fails with 409",
                        example = "order-17-confirmation")
                @Size(min = 1, max = 200)
                @Pattern(regexp = "\\p{Graph}+", message = "must not contain spaces")
                String idempotencyKey,
        @Schema(description = "Provider; defaults to the workspace default") UUID providerId,
        @Schema(
                        description =
                                "Open and click tracking for this email; defaults to the"
                                        + " workspace's tracking settings for the template's"
                                        + " category")
                @Nullable TrackingOverrideRequest tracking,
        @Schema(
                        description =
                                "Optional deadline (ISO-8601 instant) that must be in the future."
                                        + " An email still queued at or after it is cancelled"
                                        + " with MESSAGE_EXPIRED before provider handoff,"
                                        + " including between retries. A replay with the"
                                        + " idempotency key of an accepted email returns it even"
                                        + " after the deadline passed")
                @Nullable Instant expiresAt) {}
