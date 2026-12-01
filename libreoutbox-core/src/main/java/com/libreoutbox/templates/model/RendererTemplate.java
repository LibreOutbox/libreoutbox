// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The template parts sent to the renderer; absent parts are left out of the request, so only the
 * parts a template has are validated or rendered.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RendererTemplate(String subject, String preheader, String html, String text) {
    /** The parts of template content; blank optional parts are left out. */
    public static RendererTemplate of(TemplateContent content) {
        return new RendererTemplate(
                content.subject(),
                blankToNull(content.preheader()),
                content.html(),
                blankToNull(content.text()));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /** Never prints template source. */
    @Override
    public String toString() {
        return "RendererTemplate";
    }
}
