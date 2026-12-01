// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Converts render variables to plain data: maps with string keys, lists, strings, numbers and
 * booleans. Only plain data reaches the template engine; objects with behaviour (including
 * functions) are never passed to it, so templates cannot call methods.
 */
public final class TemplateContext {
    private static final int MAX_DEPTH = 32;

    private TemplateContext() {}

    /** A plain-data copy of the variables. */
    public static Map<String, Object> sanitize(Map<String, ?> variables) {
        return variables == null ? new LinkedHashMap<>() : sanitizeMap(variables, 0);
    }

    private static Object sanitize(Object value, int depth) {
        if (depth > MAX_DEPTH) {
            throw new IllegalArgumentException("Template variables are nested too deeply");
        }

        return switch (value) {
            case null -> null;
            case String text -> text;
            case Number number -> number;
            case Boolean flag -> flag;
            case Character character -> character.toString();
            case Enum<?> constant -> constant.name();
            case UUID id -> id.toString();
            case TemporalAccessor temporal -> temporal.toString();
            case CharSequence text -> text.toString();
            case Map<?, ?> map -> sanitizeMap(map, depth);
            case Collection<?> items -> sanitizeList(items, depth);
            case Object[] items -> sanitizeList(Arrays.asList(items), depth);
            default ->
                    throw new IllegalArgumentException(
                            "Unsupported template variable type " + value.getClass().getName());
        };
    }

    private static Map<String, Object> sanitizeMap(Map<?, ?> map, int depth) {
        Map<String, Object> copy = new LinkedHashMap<>();
        map.forEach((key, nested) -> copy.put(String.valueOf(key), sanitize(nested, depth + 1)));

        return copy;
    }

    private static List<Object> sanitizeList(Collection<?> items, int depth) {
        List<Object> copy = new ArrayList<>(items.size());
        items.forEach(nested -> copy.add(sanitize(nested, depth + 1)));

        return copy;
    }
}
