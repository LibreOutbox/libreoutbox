// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

/** Who observed a message event. */
public enum EventSource {
    /**
     * LibreOutbox itself: acceptance, sending, its open pixel, click redirects, unsubscribe page.
     */
    LIBREOUTBOX,
    /**
     * The provider's feedback (webhooks): deliveries, bounces, complaints, its opens and clicks.
     */
    PROVIDER
}
