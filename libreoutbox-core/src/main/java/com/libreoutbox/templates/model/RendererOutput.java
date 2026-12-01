// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

/** The rendered parts of one recipient; parts the template does not have are {@code null}. */
public record RendererOutput(String subject, String preheader, String html, String text) {
    /** Never prints email content. */
    @Override
    public String toString() {
        return "RendererOutput";
    }
}
