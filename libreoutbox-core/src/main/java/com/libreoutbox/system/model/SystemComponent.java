// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.system.model;

import java.util.Locale;

/** The separately released parts of a LibreOutbox installation. */
public enum SystemComponent {
    SERVER,
    DASHBOARD,
    RENDERER;

    /** The component's name in the published release list. */
    public String feedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
