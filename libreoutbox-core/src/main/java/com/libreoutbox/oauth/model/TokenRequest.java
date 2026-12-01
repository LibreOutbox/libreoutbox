// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.model;

/** Parameters of a token request (RFC 6749 sections 4.1.3 and 6, RFC 7636, RFC 8707). */
public record TokenRequest(
        String grantType,
        String code,
        String redirectUri,
        String clientId,
        String codeVerifier,
        String refreshToken,
        String scope,
        String resource) {
    @Override
    public String toString() {
        return "TokenRequest[grantType=" + grantType + ", clientId=" + clientId + "]";
    }
}
