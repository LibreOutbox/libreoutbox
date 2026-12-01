// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.validation;

import com.libreoutbox.common.json.JsonLimits;
import java.util.Collection;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Shape of contact attributes. Top-level keys must be valid path segments so every attribute is
 * addressable as {@code contact.attributes.<key>} in templates and predicates; values are JSON
 * scalars, lists or objects within {@link JsonLimits}. {@code null} values are allowed because a
 * null removes the attribute in a merge.
 */
public final class AttributeRules {
    public static final Pattern KEY = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private AttributeRules() {}

    /** Returns the first problem, or {@code null} when the attributes are valid. */
    public static String violation(Map<String, ?> attributes) {
        if (attributes == null) {
            return null;
        }

        for (Map.Entry<String, ?> entry : attributes.entrySet()) {
            if (entry.getKey() == null || !KEY.matcher(entry.getKey()).matches()) {
                return "keys must be 1-64 letters, digits, '_' or '-'";
            }

            if (!isJsonValue(entry.getValue())) {
                return "values must be strings, numbers, booleans, lists or objects";
            }
        }

        return JsonLimits.violation(attributes);
    }

    private static boolean isJsonValue(Object value) {
        if (value == null
                || value instanceof String
                || value instanceof Number
                || value instanceof Boolean) {
            return true;
        }

        if (value instanceof Collection<?> items) {
            return items.stream().allMatch(AttributeRules::isJsonValue);
        }

        if (value instanceof Map<?, ?> map) {
            return map.keySet().stream().allMatch(String.class::isInstance)
                    && map.values().stream().allMatch(AttributeRules::isJsonValue);
        }

        return false;
    }
}
