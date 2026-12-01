// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.predicate;

import com.libreoutbox.common.json.ObjectPaths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Validates the structure of predicates before they are stored, so evaluation never meets unknown
 * operators, invalid paths or unbounded trees. Callers restrict the readable variables with path
 * prefixes (audiences may only read {@code contact.*}).
 */
public final class PredicateValidator {
    public static final int MAX_DEPTH = 6;
    public static final int MAX_CONDITIONS = 50;

    private PredicateValidator() {}

    /** Returns human-readable problems; an empty list means the predicate is valid. */
    public static List<String> validate(
            Map<String, Object> predicate, Set<String> allowedPrefixes) {
        List<String> problems = new ArrayList<>();

        if (predicate != null && !predicate.isEmpty()) {
            int[] conditions = {0};
            check(predicate, "", 1, allowedPrefixes, problems, conditions);
        }

        return problems;
    }

    private static void check(
            Object node,
            String location,
            int depth,
            Set<String> prefixes,
            List<String> problems,
            int[] conditions) {
        if (depth > MAX_DEPTH) {
            problems.add(location(location) + "is nested deeper than " + MAX_DEPTH + " levels");

            return;
        }

        if (!(node instanceof Map<?, ?> map) || map.isEmpty()) {
            problems.add(location(location) + "must be a non-empty object");

            return;
        }

        if (map.containsKey("all") || map.containsKey("any")) {
            checkGroup(map, location, depth, prefixes, problems, conditions);
        } else if (map.containsKey("not")) {
            checkSingleKey(map, "not", location, problems);
            check(map.get("not"), location + "/not", depth + 1, prefixes, problems, conditions);
        } else {
            checkCondition(map, location, prefixes, problems, conditions);
        }
    }

    private static void checkGroup(
            Map<?, ?> map,
            String location,
            int depth,
            Set<String> prefixes,
            List<String> problems,
            int[] conditions) {
        String combinator = map.containsKey("all") ? "all" : "any";
        checkSingleKey(map, combinator, location, problems);

        if (!(map.get(combinator) instanceof List<?> items) || items.isEmpty()) {
            problems.add(location(location) + "'" + combinator + "' must be a non-empty list");

            return;
        }

        for (int index = 0; index < items.size(); index++) {
            String nested = location + "/" + combinator + "/" + index;
            check(items.get(index), nested, depth + 1, prefixes, problems, conditions);
        }
    }

    private static void checkCondition(
            Map<?, ?> map,
            String location,
            Set<String> prefixes,
            List<String> problems,
            int[] conditions) {
        conditions[0]++;

        if (conditions[0] == MAX_CONDITIONS + 1) {
            problems.add("a predicate may contain at most " + MAX_CONDITIONS + " conditions");
        }

        for (Object key : map.keySet()) {
            if (!Set.of("path", "op", "value").contains(key)) {
                problems.add(location(location) + "has unknown key '" + key + "'");
            }
        }

        checkPath(map.get("path"), location + "/path", prefixes, problems);
        checkOperator(map, location, prefixes, problems);
    }

    private static void checkOperator(
            Map<?, ?> map, String location, Set<String> prefixes, List<String> problems) {
        Object op = map.get("op");

        if (!(op instanceof String symbol) || !Predicates.Operator.isSupported(symbol)) {
            problems.add(location(location) + "has an unsupported 'op'");

            return;
        }

        Object value = map.get("value");

        if (value instanceof Map<?, ?> reference) {
            checkPath(reference.get("path"), location + "/value/path", prefixes, problems);
        } else if ("in".equals(symbol) && !(value instanceof List<?>)) {
            problems.add(location(location) + "'in' requires a list value");
        } else if (!"exists".equals(symbol)
                && value == null
                && !"eq".equals(symbol)
                && !"ne".equals(symbol)) {
            problems.add(location(location) + "'" + symbol + "' requires a value");
        }
    }

    private static void checkPath(
            Object path, String location, Set<String> prefixes, List<String> problems) {
        if (!(path instanceof String value) || !ObjectPaths.isValid(value)) {
            problems.add(location(location) + "must be a dotted variable path");

            return;
        }

        boolean allowed =
                prefixes.stream()
                        .anyMatch(prefix -> value.equals(prefix) || value.startsWith(prefix + "."));

        if (!allowed) {
            problems.add(
                    location(location)
                            + "may only read "
                            + String.join(", ", prefixes.stream().sorted().toList()));
        }
    }

    private static void checkSingleKey(
            Map<?, ?> map, String key, String location, List<String> problems) {
        if (map.size() != 1) {
            problems.add(location(location) + "'" + key + "' must be the only key of its object");
        }
    }

    private static String location(String location) {
        return location.isEmpty() ? "predicate " : "predicate" + location + " ";
    }
}
