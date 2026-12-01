// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

/** Limits of partials, matching the renderer's limits. */
public final class PartialLimits {
    /** Largest partial, in characters. */
    public static final int CONTENT = 256 * 1024;

    /** Longest display name, as for templates. */
    public static final int NAME = 100;

    /** Partial keys: letters, digits and {@code _ . / -}, not a JavaScript prototype name. */
    public static final String KEY_PATTERN =
            "^(?!(?:__proto__|constructor|prototype)$)[A-Za-z0-9_][A-Za-z0-9_./-]{0,99}$";

    private PartialLimits() {}
}
