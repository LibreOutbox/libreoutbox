// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** HTTP methods a sequence may use to call a webhook endpoint. */
public enum WebhookMethod {
    POST,
    PUT,
    PATCH;

    /** Parses a method case-insensitively; empty when it is not allowed. */
    public static Optional<WebhookMethod> parse(String value) {
        if (value == null) {
            return Optional.empty();
        }

        String upper = value.trim().toUpperCase(Locale.ROOT);

        return Arrays.stream(values()).filter(method -> method.name().equals(upper)).findFirst();
    }
}
