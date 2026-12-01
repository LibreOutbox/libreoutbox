// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

import java.util.List;
import java.util.UUID;

/**
 * A partial in the revision a template is validated, published or rendered with.
 *
 * @param key the key templates use ({@code {{> key}}})
 * @param revisionId the immutable partial revision
 * @param content the partial's source
 * @param references the partials it uses directly
 */
public record ResolvedPartial(
        String key, UUID revisionId, String content, List<String> references) {
    @Override
    public String toString() {
        return "ResolvedPartial[key=" + key + ", revisionId=" + revisionId + "]";
    }
}
