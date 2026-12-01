// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.model;

/**
 * Outcome of one webhook delivery.
 *
 * @param statusCode the HTTP status, or 0 when no response was received
 * @param retryable whether delivering again later may succeed
 * @param errorCode a stable error code, or {@code null} on success
 */
public record WebhookResult(int statusCode, boolean retryable, String errorCode) {
    public static WebhookResult success(int statusCode) {
        return new WebhookResult(statusCode, false, null);
    }

    public static WebhookResult failure(int statusCode, boolean retryable, String errorCode) {
        return new WebhookResult(statusCode, retryable, errorCode);
    }

    public boolean succeeded() {
        return errorCode == null;
    }
}
