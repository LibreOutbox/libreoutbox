// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.api.dto;

import com.libreoutbox.common.validation.ResourceKey;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Creates a webhook endpoint. */
@Schema(description = "A new webhook endpoint")
public record CreateWebhookEndpointRequest(
        @Schema(example = "crm") @NotBlank @ResourceKey String key,
        @Schema(example = "CRM") @NotBlank @Size(max = 100) String name,
        @Schema(example = "https://crm.example.com/hooks/libreoutbox") @NotBlank @Size(max = 2048)
                String url,
        @Schema(
                        description =
                                "Optional HMAC-SHA256 signing secret (32-256 characters); write-only",
                        accessMode = Schema.AccessMode.WRITE_ONLY)
                @Size(min = 32, max = 256)
                String signingSecret) {

    @Override
    public String toString() {
        return "CreateWebhookEndpointRequest[key=" + key + ", name=" + name + "]";
    }
}
