// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.api.dto;

import com.libreoutbox.common.validation.ResourceKey;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Partial update of a webhook endpoint: {@code null} fields are unchanged; an empty {@code
 * signingSecret} removes the secret.
 */
@Schema(description = "Partial update of a webhook endpoint")
public record UpdateWebhookEndpointRequest(
        @ResourceKey String key,
        @Size(min = 1, max = 100) @Pattern(regexp = ".*\\S.*", message = "must not be blank")
                String name,
        @Size(min = 1, max = 2048) String url,
        @Schema(
                        description =
                                "HMAC-SHA256 signing secret (32-256 characters); an empty string"
                                        + " removes the secret; write-only",
                        accessMode = Schema.AccessMode.WRITE_ONLY)
                @Pattern(regexp = "|.{32,256}", message = "must be empty or 32-256 characters")
                String signingSecret) {

    @Override
    public String toString() {
        return "UpdateWebhookEndpointRequest[key=" + key + ", name=" + name + "]";
    }
}
