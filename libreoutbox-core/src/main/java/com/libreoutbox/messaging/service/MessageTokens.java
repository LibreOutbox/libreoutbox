// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.crypto.SecureTokens;
import java.util.regex.Pattern;

/**
 * The two per-message secrets: the tracking token (open pixel and click redirects) and the
 * unsubscribe token. Each has 256 bits of entropy and only its SHA-256 hash is stored, so the
 * public endpoints find the message by hashing the presented token: no comparison of secrets
 * happens in application code, and a database leak does not reveal usable tokens.
 *
 * @param tracking the plaintext tracking token
 * @param unsubscribe the plaintext unsubscribe token
 */
public record MessageTokens(String tracking, String unsubscribe) {
    private static final int TOKEN_BYTES = 32;

    /** URL-safe base64 of 32 bytes without padding. */
    private static final Pattern FORMAT = Pattern.compile("[A-Za-z0-9_-]{43}");

    public static MessageTokens generate() {
        return new MessageTokens(
                SecureTokens.urlSafe(TOKEN_BYTES), SecureTokens.urlSafe(TOKEN_BYTES));
    }

    /** Whether the value can be a token at all (avoids database lookups for garbage). */
    public static boolean isWellFormed(String token) {
        return token != null && FORMAT.matcher(token).matches();
    }

    public static String hash(String token) {
        return Hashes.sha256Hex(token);
    }

    @Override
    public String toString() {
        return "MessageTokens[redacted]";
    }
}
