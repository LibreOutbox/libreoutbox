// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.policy;

import java.util.List;
import java.util.Locale;

/**
 * Recognises opens fetched by mail privacy proxies rather than by a person looking at the email:
 * Apple Mail Privacy Protection prefetches images with the bare user agent {@code Mozilla/5.0}, and
 * Google's and Yahoo's image proxies identify themselves in theirs. Such opens are recorded with
 * {@code automated = true} so reports can tell them apart.
 */
public final class PrivacyProxyPolicy {
    private static final String APPLE_PRIVACY_PROTECTION = "mozilla/5.0";
    private static final List<String> PROXY_MARKERS =
            List.of("googleimageproxy", "ggpht.com", "yahoomailproxy");

    private PrivacyProxyPolicy() {}

    public static boolean isAutomated(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return false;
        }

        String normalized = userAgent.trim().toLowerCase(Locale.ROOT);

        return normalized.equals(APPLE_PRIVACY_PROTECTION)
                || PROXY_MARKERS.stream().anyMatch(normalized::contains);
    }
}
