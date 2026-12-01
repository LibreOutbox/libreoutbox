// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.policy;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/**
 * Reduces a clicked URL to scheme, host and path for event records: query strings and fragments
 * often carry personal data or credentials (tokens, email addresses) and are dropped.
 */
public final class UrlRedaction {
    public static final int MAX_LENGTH = 2048;

    private UrlRedaction() {}

    /** The redacted URL, or {@code null} when it is not an absolute http(s) URL. */
    public static String redact(String url) {
        if (url == null) {
            return null;
        }

        try {
            URI uri = new URI(url.trim());
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);

            if (!(scheme.equals("http") || scheme.equals("https"))
                    || uri.getRawAuthority() == null) {
                return null;
            }

            String authority = uri.getRawAuthority();
            int userInfo = authority.lastIndexOf('@');
            String host = userInfo < 0 ? authority : authority.substring(userInfo + 1);
            String path = uri.getRawPath() == null ? "" : uri.getRawPath();
            String redacted = scheme + "://" + host + path;

            return redacted.length() <= MAX_LENGTH ? redacted : redacted.substring(0, MAX_LENGTH);
        } catch (URISyntaxException exception) {
            return null;
        }
    }
}
