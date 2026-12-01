// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.predicate;

import com.libreoutbox.common.json.ObjectPaths;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Evaluates predicates used by sequence conditions and audiences:
 *
 * <pre>
 * {"all": [...]} | {"any": [...]} | {"not": {...}} | {"path": "contact.attributes.plan", "op": "eq", "value": "pro"}
 * </pre>
 *
 * Predicates must be validated with {@link PredicateValidator} before evaluation; evaluation itself
 * is total and never throws for well-formed predicates (incomparable values simply do not match).
 */
public final class Predicates {
    private Predicates() {}

    @SuppressWarnings("unchecked")
    public static boolean matches(Map<String, Object> predicate, Map<String, Object> variables) {
        if (predicate == null || predicate.isEmpty()) {
            return true;
        }

        if (predicate.get("all") instanceof List<?> items) {
            return items.stream().allMatch(item -> matches((Map<String, Object>) item, variables));
        }

        if (predicate.get("any") instanceof List<?> items) {
            return items.stream().anyMatch(item -> matches((Map<String, Object>) item, variables));
        }

        if (predicate.get("not") instanceof Map<?, ?> nested) {
            return !matches((Map<String, Object>) nested, variables);
        }

        return compare(predicate, variables);
    }

    private static boolean compare(Map<String, Object> predicate, Map<String, Object> variables) {
        Object actual = ObjectPaths.get(variables, (String) predicate.get("path"));
        Object expected = resolve(predicate.get("value"), variables);
        Operator operator = Operator.of((String) predicate.get("op"));

        return switch (operator) {
            case EXISTS -> actual != null;
            case EQ -> equal(actual, expected);
            case NE -> !equal(actual, expected);
            case IN ->
                    expected instanceof List<?> values
                            && values.stream().anyMatch(v -> equal(actual, v));
            case CONTAINS -> contains(actual, expected);
            case STARTS_WITH ->
                    actual instanceof String value
                            && expected instanceof String prefix
                            && value.startsWith(prefix);
            case GT -> ordered(actual, expected) > 0;
            case GTE -> ordered(actual, expected) >= 0 && comparable(actual, expected);
            case LT -> ordered(actual, expected) < 0 && comparable(actual, expected);
            case LTE -> ordered(actual, expected) <= 0 && comparable(actual, expected);
        };
    }

    private static Object resolve(Object value, Map<String, Object> variables) {
        if (value instanceof Map<?, ?> reference && reference.get("path") instanceof String path) {
            return ObjectPaths.get(variables, path);
        }

        return value;
    }

    private static boolean contains(Object actual, Object expected) {
        if (actual instanceof String value && expected instanceof String part) {
            return value.contains(part);
        }

        if (actual instanceof List<?> values) {
            return values.stream().anyMatch(value -> equal(value, expected));
        }

        return false;
    }

    private static boolean equal(Object actual, Object expected) {
        if (actual instanceof Number left && expected instanceof Number right) {
            return decimal(left).compareTo(decimal(right)) == 0;
        }

        return Objects.equals(actual, expected);
    }

    private static boolean comparable(Object actual, Object expected) {
        return (actual instanceof Number && expected instanceof Number)
                || (actual instanceof String && expected instanceof String);
    }

    /**
     * Orders two numbers or two strings; incomparable pairs return a value that matches nothing.
     */
    private static int ordered(Object actual, Object expected) {
        if (actual instanceof Number left && expected instanceof Number right) {
            return decimal(left).compareTo(decimal(right));
        }

        if (actual instanceof String left && expected instanceof String right) {
            return left.compareTo(right);
        }

        return Integer.MIN_VALUE;
    }

    private static BigDecimal decimal(Number number) {
        return new BigDecimal(number.toString());
    }

    /** Supported comparison operators. */
    public enum Operator {
        EXISTS("exists"),
        EQ("eq"),
        NE("ne"),
        IN("in"),
        CONTAINS("contains"),
        STARTS_WITH("startsWith"),
        GT("gt"),
        GTE("gte"),
        LT("lt"),
        LTE("lte");

        private final String symbol;

        Operator(String symbol) {
            this.symbol = symbol;
        }

        public String symbol() {
            return symbol;
        }

        public static Operator of(String symbol) {
            for (Operator operator : values()) {
                if (operator.symbol.equals(symbol)) {
                    return operator;
                }
            }

            throw new IllegalArgumentException("Unsupported predicate operator: " + symbol);
        }

        public static boolean isSupported(String symbol) {
            for (Operator operator : values()) {
                if (operator.symbol.equals(symbol)) {
                    return true;
                }
            }

            return false;
        }
    }
}
