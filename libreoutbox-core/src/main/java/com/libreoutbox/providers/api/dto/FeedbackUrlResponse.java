// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** A newly issued feedback webhook URL; the previous one stops working. */
@Schema(
        description =
                "The new feedback webhook URL, shown once: the workspace's providerFeedbackUrl"
                        + " template (links) with the token, or the default")
public record FeedbackUrlResponse(
        @Schema(example = "https://api.example.com/api/v1/provider-feedback/3q2...") String url) {
    @Override
    public String toString() {
        return "FeedbackUrlResponse[hidden]";
    }
}
