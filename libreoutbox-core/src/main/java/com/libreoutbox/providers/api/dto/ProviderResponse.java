// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.libreoutbox.providers.model.ProviderStatus;
import com.libreoutbox.providers.model.TrackingSource;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A provider without secrets. */
@Schema(description = "A provider")
public record ProviderResponse(
        UUID id,
        String name,
        String type,
        String fromEmail,
        @Nullable String fromName,
        @Nullable String replyTo,
        @Schema(description = "SMTP settings; null for other types")
                @Nullable SmtpSettingsResponse smtp,
        @Schema(description = "Non-secret provider settings") Map<String, Object> settings,
        @Schema(description = "Names of the secret settings that are stored")
                List<String> configuredSecrets,
        @Schema(
                        description =
                                "Send rate limit; null when the default of its type or server applies")
                @Nullable Integer maxSendsPerSecond,
        @Schema(description = "Provider feedback (webhooks)") ProviderFeedbackResponse feedback,
        @Schema(description = "Who tracks opens and clicks of emails sent through this provider")
                TrackingSource trackingSource,
        @Schema(description = "Whether this is the workspace's default provider")
                @JsonProperty("default")
                boolean isDefault,
        ProviderStatus status,
        @Nullable Instant lastTestedAt,
        @Nullable Boolean lastTestSucceeded,
        Instant createdAt,
        Instant updatedAt) {}
