// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

import java.util.UUID;

/**
 * A published template revision rendered for one recipient.
 *
 * @param templateId the template
 * @param revisionId the rendered revision
 * @param revision the revision number
 * @param category the category of the revision
 * @param subject the single-line subject
 * @param html the HTML body
 * @param text the plain-text body
 */
public record RenderedEmail(
        UUID templateId,
        UUID revisionId,
        int revision,
        TemplateCategory category,
        String subject,
        String html,
        String text) {
    @Override
    public String toString() {
        return "RenderedEmail[templateId=" + templateId + ", revisionId=" + revisionId + "]";
    }
}
