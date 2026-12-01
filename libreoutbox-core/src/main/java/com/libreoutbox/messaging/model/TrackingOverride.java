// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

/**
 * Per-send override of the workspace's tracking defaults; a {@code null} field keeps the default.
 *
 * @param opens track opens, or {@code null}
 * @param clicks track clicks, or {@code null}
 */
public record TrackingOverride(Boolean opens, Boolean clicks) {
    public static final TrackingOverride NONE = new TrackingOverride(null, null);
}
