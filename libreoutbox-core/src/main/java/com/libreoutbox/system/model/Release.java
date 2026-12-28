// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.system.model;

import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * The latest release of a component.
 *
 * @param latest its version
 * @param releaseUrl its release notes
 * @param minimumSecure the oldest version without a known security issue, when one was published
 */
public record Release(
        @Nullable String latest, @Nullable String releaseUrl, @Nullable String minimumSecure) {
    private static final Pattern VERSION = Pattern.compile("\\d{1,6}\\.\\d{1,6}\\.\\d{1,6}");
    private static final Pattern HTTPS_URL = Pattern.compile("https://[^\\s\"<>]{1,500}");

    /** Whether every value has the expected form; the dashboard compares and links to them. */
    public boolean isValid() {
        return latest != null
                && VERSION.matcher(latest).matches()
                && releaseUrl != null
                && HTTPS_URL.matcher(releaseUrl).matches()
                && (minimumSecure == null || VERSION.matcher(minimumSecure).matches());
    }
}
