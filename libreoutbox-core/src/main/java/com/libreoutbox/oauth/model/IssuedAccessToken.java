// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.model;

/** A new opaque access token and its lifetime in seconds. */
public record IssuedAccessToken(String value, long expiresIn) {
    @Override
    public String toString() {
        return "IssuedAccessToken[expiresIn=" + expiresIn + "]";
    }
}
