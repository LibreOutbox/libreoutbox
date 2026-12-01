// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.predicate;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class PredicateValidatorTest {
    private static final Set<String> CONTACT = Set.of("contact");

    @Test
    void given_validNestedPredicate_when_validate_then_noProblems() {
        // GIVEN
        Map<String, Object> predicate =
                Map.of(
                        "all",
                        List.of(
                                Map.of(
                                        "path",
                                        "contact.attributes.plan",
                                        "op",
                                        "eq",
                                        "value",
                                        "pro"),
                                Map.of("not", Map.of("path", "contact.email", "op", "exists")),
                                Map.of(
                                        "any",
                                        List.of(
                                                Map.of(
                                                        "path",
                                                        "contact.attributes.age",
                                                        "op",
                                                        "gt",
                                                        "value",
                                                        Map.of(
                                                                "path",
                                                                "contact.attributes.min"))))));

        // WHEN
        List<String> problems = PredicateValidator.validate(predicate, CONTACT);

        // THEN
        assertThat(problems).isEmpty();
    }

    @Test
    void given_emptyPredicate_when_validate_then_valid() {
        // WHEN
        List<String> problems = PredicateValidator.validate(Map.of(), CONTACT);

        // THEN
        assertThat(problems).isEmpty();
    }

    static List<Arguments> invalid() {
        Map<String, Object> missingValue = new HashMap<>();
        missingValue.put("path", "contact.email");
        missingValue.put("op", "gt");

        return List.of(
                Arguments.of(
                        Map.of("path", "event.name", "op", "eq", "value", "x"), "may only read"),
                Arguments.of(
                        Map.of("path", "contact..email", "op", "eq", "value", "x"),
                        "dotted variable path"),
                Arguments.of(
                        Map.of("path", "contact.email", "op", "regex", "value", "x"),
                        "unsupported 'op'"),
                Arguments.of(
                        Map.of("path", "contact.email", "op", "in", "value", "x"),
                        "'in' requires a list"),
                Arguments.of(missingValue, "requires a value"),
                Arguments.of(
                        Map.of("path", "contact.email", "op", "eq", "value", "x", "extra", 1),
                        "unknown key"),
                Arguments.of(Map.of("all", List.of()), "non-empty list"),
                Arguments.of(Map.of("all", List.of(Map.of())), "non-empty object"),
                Arguments.of(
                        Map.of(
                                "not",
                                Map.of("path", "contact.email", "op", "exists"),
                                "all",
                                List.of()),
                        "only key"),
                Arguments.of(
                        Map.of(
                                "path",
                                "contact.email",
                                "op",
                                "eq",
                                "value",
                                Map.of("path", "secret.key")),
                        "may only read"));
    }

    @ParameterizedTest
    @MethodSource("invalid")
    void given_invalidPredicate_when_validate_then_problemIsReported(
            Map<String, Object> predicate, String expected) {
        // WHEN
        List<String> problems = PredicateValidator.validate(predicate, CONTACT);

        // THEN
        assertThat(problems).anySatisfy(problem -> assertThat(problem).contains(expected));
    }

    @Test
    void given_tooDeepPredicate_when_validate_then_depthIsReported() {
        // GIVEN
        Map<String, Object> predicate = Map.of("path", "contact.email", "op", "exists");

        for (int level = 0; level < PredicateValidator.MAX_DEPTH + 1; level++) {
            predicate = Map.of("not", predicate);
        }

        // WHEN
        List<String> problems = PredicateValidator.validate(predicate, CONTACT);

        // THEN
        assertThat(problems).anySatisfy(problem -> assertThat(problem).contains("nested deeper"));
    }

    @Test
    void given_tooManyConditions_when_validate_then_limitIsReported() {
        // GIVEN
        List<Object> conditions = new ArrayList<>();

        for (int index = 0; index <= PredicateValidator.MAX_CONDITIONS; index++) {
            conditions.add(Map.of("path", "contact.email", "op", "exists"));
        }

        // WHEN
        List<String> problems = PredicateValidator.validate(Map.of("any", conditions), CONTACT);

        // THEN
        assertThat(problems)
                .containsExactly(
                        "a predicate may contain at most "
                                + PredicateValidator.MAX_CONDITIONS
                                + " conditions");
    }
}
