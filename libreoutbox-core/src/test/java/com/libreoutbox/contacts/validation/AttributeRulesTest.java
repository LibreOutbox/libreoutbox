// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class AttributeRulesTest {

    @Test
    void given_jsonValuesAndNullRemovals_when_violation_then_valid() {
        // GIVEN
        Map<String, Object> attributes = new HashMap<>();
        attributes.put("firstName", "Ada");
        attributes.put("age_years", 36);
        attributes.put("vip-tier", true);
        attributes.put("tags", List.of("a", 1, Map.of("nested key ok", 2.5)));
        attributes.put("removeMe", null);

        // WHEN
        String violation = AttributeRules.violation(attributes);

        // THEN
        assertThat(violation).isNull();
        assertThat(AttributeRules.violation(null)).isNull();
    }

    static Stream<Arguments> invalidAttributes() {
        return Stream.of(
                Arguments.of(Map.of("first name", "Ada"), "keys"),
                Arguments.of(Map.of("a.b", 1), "keys"),
                Arguments.of(Map.of("", 1), "keys"),
                Arguments.of(Map.of("k".repeat(65), 1), "keys"),
                Arguments.of(Map.of("when", Instant.EPOCH), "values"),
                Arguments.of(Map.of("list", List.of(Instant.EPOCH)), "values"),
                Arguments.of(Map.of("map", Map.of(1, "x")), "values"),
                Arguments.of(Map.of("big", "x".repeat(70_000)), "characters"));
    }

    @ParameterizedTest
    @MethodSource("invalidAttributes")
    void given_invalidAttributes_when_violation_then_described(
            Map<String, Object> attributes, String expected) {
        // WHEN
        String violation = AttributeRules.violation(attributes);

        // THEN
        assertThat(violation).contains(expected);
    }
}
