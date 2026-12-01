// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.mapper;

import com.libreoutbox.webhooks.api.dto.WebhookEndpointResponse;
import com.libreoutbox.webhooks.entity.WebhookEndpoint;

/** Maps webhook endpoints to responses. */
public final class WebhookEndpointMapper {
    private WebhookEndpointMapper() {}

    public static WebhookEndpointResponse toResponse(WebhookEndpoint endpoint) {
        return new WebhookEndpointResponse(
                endpoint.getId(),
                endpoint.getKey(),
                endpoint.getName(),
                endpoint.getUrl(),
                endpoint.hasSecret(),
                endpoint.getCreatedAt(),
                endpoint.getUpdatedAt());
    }
}
