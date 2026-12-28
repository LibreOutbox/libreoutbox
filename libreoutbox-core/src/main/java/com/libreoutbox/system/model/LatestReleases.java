// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.system.model;

import java.time.Instant;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The latest known releases.
 *
 * @param checkedAt when they were last fetched successfully; null before the first success
 */
public record LatestReleases(Map<SystemComponent, Release> releases, @Nullable Instant checkedAt) {
    public static final LatestReleases NONE = new LatestReleases(Map.of(), null);
}
