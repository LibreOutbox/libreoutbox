// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

/**
 * Helpers for verifying webhook calls in constant time and identifying events without provider ids.
 * Secrets are compared as SHA-256 digests with {@link MessageDigest#isEqual}, so neither content
 * nor length leaks through timing.
 */
public final class FeedbackAuthenticity {
    private static final String BEARER = "bearer ";
    private static final String BASIC = "basic ";

    private FeedbackAuthenticity() {}

    /**
     * Whether the request carries the expected token as {@code Authorization: Bearer <token>} or as
     * the password of {@code Authorization: Basic} (any user name).
     */
    public static boolean hasToken(FeedbackRequest request, String expected) {
        Optional<String> presented =
                request.header("Authorization").flatMap(FeedbackAuthenticity::credential);

        return presented.isPresent() && constantTimeEquals(presented.get(), expected);
    }

    /** Compares two secrets in constant time. */
    public static boolean constantTimeEquals(String presented, String expected) {
        return MessageDigest.isEqual(sha256(presented), sha256(expected));
    }

    /** A hex SHA-256 of the text, for event ids of providers that assign none. */
    public static String eventId(String prefix, String canonicalEvent) {
        return prefix + ":" + HexFormat.of().formatHex(sha256(canonicalEvent));
    }

    private static Optional<String> credential(String authorization) {
        String lower = authorization.toLowerCase(Locale.ROOT);

        if (lower.startsWith(BEARER)) {
            return Optional.of(authorization.substring(BEARER.length()).trim());
        }

        if (lower.startsWith(BASIC)) {
            return basicPassword(authorization.substring(BASIC.length()).trim());
        }

        return Optional.empty();
    }

    private static Optional<String> basicPassword(String encoded) {
        try {
            String decoded =
                    new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
            int colon = decoded.indexOf(':');

            return colon < 0 ? Optional.empty() : Optional.of(decoded.substring(colon + 1));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
