// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.engine;

import java.util.List;

/**
 * HTML with tracking applied.
 *
 * @param html the rewritten HTML
 * @param links original URLs of the rewritten links; the index is part of the click URL
 */
public record TrackedHtml(String html, List<String> links) {

    public TrackedHtml {
        links = List.copyOf(links);
    }

    @Override
    public String toString() {
        return "TrackedHtml[links=" + links.size() + "]";
    }
}
