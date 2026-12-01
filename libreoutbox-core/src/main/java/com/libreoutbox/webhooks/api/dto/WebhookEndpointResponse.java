// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/** A webhook endpoint without its signing secret. */
@Schema(description = "A webhook endpoint")
public record WebhookEndpointResponse(
        UUID id,
        String key,
        String name,
        String url,
        @Schema(description = "Whether requests are signed") boolean signingSecretConfigured,
        Instant createdAt,
        Instant updatedAt) {}
