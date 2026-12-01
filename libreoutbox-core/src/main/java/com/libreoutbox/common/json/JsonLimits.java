// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.json;

import java.util.Collection;
import java.util.Map;

/**
 * Bounds the size and nesting of free-form JSON supplied by clients (contact attributes, event
 * data, template data) so a single request cannot exhaust memory or storage.
 */
public final class JsonLimits {
    public static final int MAX_DEPTH = 8;
    public static final int MAX_KEYS = 200;
    public static final int MAX_SERIALIZED_CHARS = 64 * 1024;

    private JsonLimits() {}

    /**
     * Returns a description of the first violated limit, or {@code null} when the value is valid.
     */
    public static String violation(Map<String, ?> value) {
        if (value == null) {
            return null;
        }

        int[] keys = {0};
        String structural = check(value, 1, keys);

        if (structural != null) {
            return structural;
        }

        if (Json.write(value).length() > MAX_SERIALIZED_CHARS) {
            return "must not exceed " + MAX_SERIALIZED_CHARS + " characters as JSON";
        }

        return null;
    }

    private static String check(Object value, int depth, int[] keys) {
        if (depth > MAX_DEPTH) {
            return "must not be nested deeper than " + MAX_DEPTH + " levels";
        }

        if (value instanceof Map<?, ?> map) {
            keys[0] += map.size();

            if (keys[0] > MAX_KEYS) {
                return "must not contain more than " + MAX_KEYS + " keys";
            }

            for (Object nested : map.values()) {
                String violation = check(nested, depth + 1, keys);

                if (violation != null) {
                    return violation;
                }
            }
        } else if (value instanceof Collection<?> items) {
            for (Object nested : items) {
                String violation = check(nested, depth + 1, keys);

                if (violation != null) {
                    return violation;
                }
            }
        }

        return null;
    }
}
