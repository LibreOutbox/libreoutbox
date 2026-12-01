// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class PredicatesTest {
    private static final Map<String, Object> VARIABLES =
            Map.of(
                    "contact",
                    Map.of(
                            "email",
                            "ada@example.com",
                            "subscribed",
                            true,
                            "attributes",
                            Map.of(
                                    "plan",
                                    "pro",
                                    "age",
                                    36,
                                    "score",
                                    9.5,
                                    "tags",
                                    List.of("beta", "vip"),
                                    "limit",
                                    40)));

    static List<Arguments> conditions() {
        return List.of(
                Arguments.of(condition("contact.attributes.plan", "eq", "pro"), true),
                Arguments.of(condition("contact.attributes.plan", "eq", "free"), false),
                Arguments.of(condition("contact.attributes.plan", "ne", "free"), true),
                Arguments.of(condition("contact.attributes.age", "eq", 36.0), true),
                Arguments.of(condition("contact.attributes.age", "gt", 30), true),
                Arguments.of(condition("contact.attributes.age", "gte", 36), true),
                Arguments.of(condition("contact.attributes.age", "lt", 36), false),
                Arguments.of(condition("contact.attributes.age", "lte", 36), true),
                Arguments.of(condition("contact.attributes.score", "gt", 9), true),
                Arguments.of(
                        condition("contact.attributes.plan", "in", List.of("pro", "team")), true),
                Arguments.of(condition("contact.attributes.plan", "in", List.of("free")), false),
                Arguments.of(condition("contact.email", "contains", "@example"), true),
                Arguments.of(condition("contact.email", "startsWith", "ada"), true),
                Arguments.of(condition("contact.email", "startsWith", "bob"), false),
                Arguments.of(condition("contact.attributes.tags", "contains", "vip"), true),
                Arguments.of(condition("contact.attributes.tags", "contains", "nope"), false),
                Arguments.of(condition("contact.attributes.missing", "exists", null), false),
                Arguments.of(condition("contact.attributes.plan", "exists", null), true),
                Arguments.of(condition("contact.attributes.missing", "eq", null), true),
                Arguments.of(condition("contact.attributes.missing", "ne", false), true),
                Arguments.of(condition("contact.attributes.plan", "gt", 3), false),
                Arguments.of(condition("contact.attributes.plan", "lt", 3), false),
                Arguments.of(condition("contact.attributes.age", "lte", "z"), false),
                Arguments.of(condition("contact.attributes.plan", "gte", "pro"), true),
                Arguments.of(
                        condition(
                                "contact.attributes.age",
                                "lt",
                                Map.of("path", "contact.attributes.limit")),
                        true));
    }

    @ParameterizedTest
    @MethodSource("conditions")
    void given_condition_when_matches_then_expectedResult(
            Map<String, Object> predicate, boolean expected) {
        // WHEN
        boolean result = Predicates.matches(predicate, VARIABLES);

        // THEN
        assertThat(result).isEqualTo(expected);
    }

    @Test
    void given_emptyOrNullPredicate_when_matches_then_everythingMatches() {
        // WHEN
        boolean empty = Predicates.matches(Map.of(), VARIABLES);
        boolean nullPredicate = Predicates.matches(null, VARIABLES);

        // THEN
        assertThat(empty).isTrue();
        assertThat(nullPredicate).isTrue();
    }

    @Test
    void given_groups_when_matches_then_combinatorsApply() {
        // GIVEN
        Map<String, Object> pro = condition("contact.attributes.plan", "eq", "pro");
        Map<String, Object> free = condition("contact.attributes.plan", "eq", "free");

        // WHEN
        boolean all = Predicates.matches(Map.of("all", List.of(pro, free)), VARIABLES);
        boolean any = Predicates.matches(Map.of("any", List.of(pro, free)), VARIABLES);
        boolean not = Predicates.matches(Map.of("not", free), VARIABLES);

        // THEN
        assertThat(all).isFalse();
        assertThat(any).isTrue();
        assertThat(not).isTrue();
    }

    @Test
    void given_unknownOperator_when_matches_then_rejected() {
        // GIVEN
        Map<String, Object> predicate = condition("contact.email", "regex", ".*");

        // WHEN
        // THEN
        assertThatThrownBy(() -> Predicates.matches(predicate, VARIABLES))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Map<String, Object> condition(String path, String op, Object value) {
        var map = new HashMap<String, Object>();
        map.put("path", path);
        map.put("op", op);
        map.put("value", value);

        return map;
    }
}
