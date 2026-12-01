// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

import java.util.Map;
import java.util.UUID;

/**
 * Everything the renderer needs for one template revision (or a draft): its content and the
 * partials it uses, by name.
 *
 * @param templateId the template
 * @param revisionId the revision, or {@code null} for a draft
 * @param revisionNumber the revision number, or 0 for a draft
 * @param category the category
 * @param content the template parts
 * @param partials partial sources by name
 */
public record RenderSource(
        UUID templateId,
        UUID revisionId,
        int revisionNumber,
        TemplateCategory category,
        TemplateContent content,
        Map<String, String> partials) {
    @Override
    public String toString() {
        return "RenderSource[templateId=" + templateId + ", revisionId=" + revisionId + "]";
    }
}
