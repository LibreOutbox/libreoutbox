// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.policy;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Recognises links that probably carry a one-time or personal credential (password resets, magic
 * sign-in links, signed download URLs, confirmation tokens), so a preview of a sent email can warn
 * before such a link is opened: opening it could consume the token or act as the recipient. It is a
 * heuristic on the URL alone; false positives are acceptable, the link is only flagged.
 */
public final class OneTimeLinkPolicy {
    /** Query parameter names that usually carry tokens or signatures. */
    private static final Set<String> TOKEN_PARAMETERS =
            Set.of(
                    "token",
                    "access_token",
                    "id_token",
                    "auth",
                    "code",
                    "key",
                    "otp",
                    "nonce",
                    "hash",
                    "sig",
                    "signature",
                    "session",
                    "secret",
                    "ticket",
                    "jwt",
                    "reset",
                    "verify",
                    "confirm",
                    "magic",
                    "expires",
                    "x-amz-signature",
                    "x-goog-signature");

    /** Path segments that name one-time actions. */
    private static final Set<String> TOKEN_SEGMENTS =
            Set.of(
                    "reset",
                    "reset-password",
                    "password-reset",
                    "verify",
                    "confirm",
                    "activate",
                    "magic",
                    "magic-link",
                    "login",
                    "signin",
                    "unsubscribe",
                    "invite",
                    "invitation");

    /** A long run of letters, digits and URL-safe symbols with both letters and digits. */
    private static final Pattern RANDOM =
            Pattern.compile("^(?=.*[A-Za-z])(?=.*[0-9])[A-Za-z0-9_\\-.~+/=%]{20,}$");

    /** Hex strings of hash or token length. */
    private static final Pattern HEX = Pattern.compile("^[0-9a-fA-F]{24,}$");

    private OneTimeLinkPolicy() {}

    /** Whether the URL looks like it carries a one-time or personal token. */
    public static boolean looksOneTime(String url) {
        URI uri;

        try {
            uri = new URI(url);
        } catch (URISyntaxException exception) {
            return false;
        }

        return hasTokenQuery(uri.getRawQuery()) || hasTokenPath(uri.getRawPath());
    }

    private static boolean hasTokenQuery(String query) {
        if (query == null || query.isEmpty()) {
            return false;
        }

        for (String pair : query.split("&", -1)) {
            int separator = pair.indexOf('=');
            String name =
                    (separator < 0 ? pair : pair.substring(0, separator)).toLowerCase(Locale.ROOT);
            String value = separator < 0 ? "" : pair.substring(separator + 1);

            if (TOKEN_PARAMETERS.contains(name) || looksRandom(value)) {
                return true;
            }
        }

        return false;
    }

    private static boolean hasTokenPath(String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }

        for (String segment : path.split("/", -1)) {
            if (TOKEN_SEGMENTS.contains(segment.toLowerCase(Locale.ROOT)) || looksRandom(segment)) {
                return true;
            }
        }

        return false;
    }

    private static boolean looksRandom(String value) {
        return RANDOM.matcher(value).matches() || HEX.matcher(value).matches();
    }
}
