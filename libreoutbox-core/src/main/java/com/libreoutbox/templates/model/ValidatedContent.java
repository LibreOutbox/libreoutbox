// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

import java.util.List;

/**
 * What the renderer reported for valid template or partial content.
 *
 * @param variables the data paths it reads (for editor hints and rules such as the unsubscribe
 *     link)
 * @param partials every partial it uses, directly or indirectly
 * @param directPartials the partials its own source names
 * @param used the partial revisions it was validated with (pinned when a template is published)
 */
public record ValidatedContent(
        List<String> variables,
        List<String> partials,
        List<String> directPartials,
        List<ResolvedPartial> used) {}
