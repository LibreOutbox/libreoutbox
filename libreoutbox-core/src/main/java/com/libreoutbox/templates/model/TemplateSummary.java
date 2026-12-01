// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

import java.util.UUID;

/**
 * Identity and publication state of a template, for features that reference templates.
 *
 * @param id the template
 * @param key the key unique per workspace
 * @param name the display name
 * @param category the draft's category
 * @param publishedRevisionId the published revision, or {@code null}
 * @param publishedRevision the published revision number, or {@code null}
 * @param publishedCategory the category of the published revision, or {@code null}
 */
public record TemplateSummary(
        UUID id,
        String key,
        String name,
        TemplateCategory category,
        UUID publishedRevisionId,
        Integer publishedRevision,
        TemplateCategory publishedCategory) {}
