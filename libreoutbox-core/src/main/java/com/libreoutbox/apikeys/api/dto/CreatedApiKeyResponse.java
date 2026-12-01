// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.apikeys.api.dto;

/** A new API key; the secret is shown only once. */
public record CreatedApiKeyResponse(ApiKeyResponse apiKey, String secret) {
    @Override
    public String toString() {
        return "CreatedApiKeyResponse[apiKey=" + apiKey + "]";
    }
}
