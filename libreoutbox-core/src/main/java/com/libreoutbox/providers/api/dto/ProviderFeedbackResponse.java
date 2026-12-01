// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * Feedback webhooks of a provider. The webhook URL contains a secret token and is only returned
 * when the provider is created and when the URL is rotated.
 */
@Schema(description = "Provider feedback (delivery, bounce, complaint webhooks)")
public record ProviderFeedbackResponse(
        @Schema(description = "Whether the provider sends feedback webhooks") boolean supported,
        @Schema(description = "Whether a webhook URL has been issued") boolean configured,
        @Schema(
                        description =
                                "The webhook URL to configure at the provider (built from the workspace's"
                                        + " providerFeedbackUrl template when set); only returned"
                                        + " once")
                @Nullable String url) {
    @Override
    public String toString() {
        return "ProviderFeedbackResponse[supported="
                + supported
                + ", configured="
                + configured
                + "]";
    }
}
