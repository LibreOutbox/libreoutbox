// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

/**
 * A rendered email.
 *
 * @param subject the single-line subject
 * @param html the HTML body including the hidden preheader
 * @param text the plain-text body
 */
public record RenderedParts(String subject, String html, String text) {
    @Override
    public String toString() {
        return "RenderedParts[subjectLength=" + subject.length() + "]";
    }
}
