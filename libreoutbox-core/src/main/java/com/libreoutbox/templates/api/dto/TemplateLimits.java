// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

/** Maximum lengths of template parts, in characters. */
public final class TemplateLimits {
    public static final int SUBJECT = 1024;
    public static final int PREHEADER = 1024;
    public static final int HTML = 512 * 1024;
    public static final int TEXT = 256 * 1024;

    private TemplateLimits() {}
}
