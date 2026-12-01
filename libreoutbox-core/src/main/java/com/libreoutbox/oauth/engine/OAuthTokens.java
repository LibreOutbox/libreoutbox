// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.engine;

import com.libreoutbox.common.crypto.SecureTokens;

/**
 * Opaque secrets of the authorization server, 256 random bits each, stored only as SHA-256 hashes.
 * The prefixes make leaked values recognizable (secret scanning) and never collide with API keys
 * ({@code lo_}).
 */
public final class OAuthTokens {
    public static final String ACCESS_TOKEN_PREFIX = "loat_";
    public static final String REFRESH_TOKEN_PREFIX = "lort_";
    public static final String CODE_PREFIX = "loac_";
    public static final String REQUEST_HANDLE_PREFIX = "loar_";

    private OAuthTokens() {}

    public static String accessToken() {
        return ACCESS_TOKEN_PREFIX + SecureTokens.urlSafe();
    }

    public static String refreshToken() {
        return REFRESH_TOKEN_PREFIX + SecureTokens.urlSafe();
    }

    public static String authorizationCode() {
        return CODE_PREFIX + SecureTokens.urlSafe();
    }

    public static String requestHandle() {
        return REQUEST_HANDLE_PREFIX + SecureTokens.urlSafe();
    }
}
