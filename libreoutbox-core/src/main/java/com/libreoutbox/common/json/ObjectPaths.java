// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.json;

import java.util.Map;
import java.util.regex.Pattern;

/** Reads values from nested maps with dotted paths such as {@code contact.attributes.plan}. */
public final class ObjectPaths {
    /** Segments are identifiers; no indexes or wildcards, so paths stay predictable and cheap. */
    public static final Pattern PATH =
            Pattern.compile("[A-Za-z_][A-Za-z0-9_-]{0,63}(\\.[A-Za-z0-9_-]{1,64}){0,9}");

    private ObjectPaths() {}

    public static boolean isValid(String path) {
        return path != null && PATH.matcher(path).matches();
    }

    /** Returns the value at the path, or {@code null} when any segment is missing. */
    public static Object get(Map<String, ?> root, String path) {
        if (root == null || path == null) {
            return null;
        }

        Object current = root;

        for (String segment : path.split("\\.", -1)) {
            if (!(current instanceof Map<?, ?> map)) {
                return null;
            }

            current = map.get(segment);
        }

        return current;
    }
}
