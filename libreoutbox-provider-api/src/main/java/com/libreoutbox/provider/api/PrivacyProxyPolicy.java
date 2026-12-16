// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import java.util.Locale;

/**
 * Identifies image requests that mail clients make before anyone reads the message, for tracking
 * pixels and provider feedback. Apple Mail Privacy Protection prefetches with the bare user agent
 * {@code Mozilla/5.0}, and Gmail prefetches with one fixed signature. Such opens are recorded with
 * {@code automated = true} so reports can tell them apart.
 *
 * <p>Image proxies that fetch when the recipient opens the message (Gmail's and Yahoo's, whose user
 * agents name the proxy) are opens by a person and are not matched.
 */
public final class PrivacyProxyPolicy {
    private static final String APPLE_PRIVACY_PROTECTION = "mozilla/5.0";
    // Gmail prefetch can omit the usual GoogleImageProxy marker. Match the complete signature.
    // https://bird.com/blog/gmail-prefetching-images
    private static final String GMAIL_PREFETCH =
            "mozilla/5.0 (windows nt 10.0; win64; x64) applewebkit/537.36 (khtml, like gecko) chrome/42.0.2311.135 safari/537.36 edge/12.246 mozilla/5.0";

    private PrivacyProxyPolicy() {}

    public static boolean isAutomated(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return false;
        }

        String normalized = userAgent.trim().toLowerCase(Locale.ROOT);

        return normalized.equals(APPLE_PRIVACY_PROTECTION) || normalized.equals(GMAIL_PREFETCH);
    }
}
