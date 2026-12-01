// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.crypto;

import java.security.SecureRandom;
import java.util.Base64;

/** Generates unguessable tokens (session tokens, API keys, invitation and unsubscribe secrets). */
public final class SecureTokens {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();

    private SecureTokens() {}

    /** A URL-safe token with {@code bytes} bytes of entropy (32 bytes = 256 bits by default). */
    public static String urlSafe(int bytes) {
        byte[] buffer = new byte[bytes];
        RANDOM.nextBytes(buffer);

        return URL_ENCODER.encodeToString(buffer);
    }

    public static String urlSafe() {
        return urlSafe(32);
    }

    public static byte[] randomBytes(int length) {
        byte[] buffer = new byte[length];
        RANDOM.nextBytes(buffer);

        return buffer;
    }
}
