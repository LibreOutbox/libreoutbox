// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Merge semantics of contact attributes (PATCH and the sequence {@code UPDATE_CONTACT} step): each
 * top-level key of the patch replaces the stored value, and a key set to {@code null} removes the
 * attribute. Nested objects are replaced, not merged, so clients can remove nested keys.
 */
public final class AttributeMerge {
    private AttributeMerge() {}

    /** Returns a new map; neither argument is modified. */
    public static Map<String, Object> merge(Map<String, Object> current, Map<String, ?> patch) {
        Map<String, Object> merged = new LinkedHashMap<>(current == null ? Map.of() : current);

        if (patch == null) {
            return merged;
        }

        patch.forEach((key, value) -> {
            if (value == null) {
                merged.remove(key);
            } else {
                merged.put(key, value);
            }
        });

        return merged;
    }
}
