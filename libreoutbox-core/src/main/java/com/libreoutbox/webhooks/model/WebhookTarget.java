// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.model;

import java.util.UUID;

/**
 * A resolved endpoint with its decrypted signing secret. {@link #toString()} hides the secret.
 *
 * @param endpointId the endpoint
 * @param url the target URL
 * @param signingSecret the HMAC secret, or {@code null} when requests are not signed
 */
public record WebhookTarget(UUID endpointId, String url, String signingSecret) {
    @Override
    public String toString() {
        return "WebhookTarget[endpointId="
                + endpointId
                + ", signed="
                + (signingSecret != null)
                + "]";
    }
}
