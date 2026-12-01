// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.json;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JsonUtilitiesTest {

    @Test
    void given_nestedMap_when_getPath_then_valueOrNull() {
        // GIVEN
        Map<String, Object> root = Map.of("contact", Map.of("attributes", Map.of("plan", "pro")));

        // WHEN
        Object found = ObjectPaths.get(root, "contact.attributes.plan");
        Object missing = ObjectPaths.get(root, "contact.attributes.age");
        Object throughScalar = ObjectPaths.get(root, "contact.attributes.plan.length");
        Object nullRoot = ObjectPaths.get(null, "a");

        // THEN
        assertThat(found).isEqualTo("pro");
        assertThat(missing).isNull();
        assertThat(throughScalar).isNull();
        assertThat(nullRoot).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ".a", "a.", "a..b", "1abc", "a b", "a.b.c.d.e.f.g.h.i.j.k"})
    void given_invalidPath_when_isValid_then_false(String path) {
        // WHEN
        boolean valid = ObjectPaths.isValid(path);

        // THEN
        assertThat(valid).isFalse();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"contact", "contact.email", "event.data.order-id", "run.data.items_count"})
    void given_validPath_when_isValid_then_true(String path) {
        // WHEN
        boolean valid = ObjectPaths.isValid(path);

        // THEN
        assertThat(valid).isTrue();
    }

    @Test
    void given_reasonableMap_when_checkingLimits_then_noViolation() {
        // WHEN
        String violation =
                JsonLimits.violation(
                        Map.of("name", "Ada", "tags", List.of("a", "b"), "nested", Map.of("x", 1)));

        // THEN
        assertThat(violation).isNull();
        assertThat(JsonLimits.violation(null)).isNull();
    }

    @Test
    void given_tooDeepMap_when_checkingLimits_then_depthViolation() {
        // GIVEN
        Map<String, Object> value = Map.of("leaf", 1);

        for (int level = 0; level < JsonLimits.MAX_DEPTH; level++) {
            value = Map.of("level", value);
        }

        // WHEN
        String violation = JsonLimits.violation(value);

        // THEN
        assertThat(violation).contains("nested deeper");
    }

    @Test
    void given_tooManyKeys_when_checkingLimits_then_keyViolation() {
        // GIVEN
        Map<String, Object> value = new HashMap<>();

        for (int index = 0; index <= JsonLimits.MAX_KEYS; index++) {
            value.put("k" + index, index);
        }

        // WHEN
        String violation = JsonLimits.violation(value);

        // THEN
        assertThat(violation).contains("keys");
    }

    @Test
    void given_hugeValue_when_checkingLimits_then_sizeViolation() {
        // WHEN
        String violation =
                JsonLimits.violation(Map.of("big", "x".repeat(JsonLimits.MAX_SERIALIZED_CHARS)));

        // THEN
        assertThat(violation).contains("characters");
    }

    @Test
    void given_listOfDeepMaps_when_checkingLimits_then_depthCountsListsToo() {
        // GIVEN
        Object value = List.of(Map.of("a", 1));

        for (int level = 0; level < JsonLimits.MAX_DEPTH; level++) {
            value = List.of(value);
        }

        // WHEN
        String violation = JsonLimits.violation(Map.of("items", value));

        // THEN
        assertThat(violation).contains("nested deeper");
    }

    @Test
    void given_map_when_convertedToColumnAndBack_then_equalAndBlankBecomesEmpty() {
        // GIVEN
        JsonMapConverter converter = new JsonMapConverter();
        Map<String, Object> value = Map.of("plan", "pro", "age", 36);

        // WHEN
        Map<String, Object> roundTrip =
                converter.convertToEntityAttribute(converter.convertToDatabaseColumn(value));

        // THEN
        assertThat(roundTrip).isEqualTo(value);
        assertThat(converter.convertToDatabaseColumn(null)).isEqualTo("{}");
        assertThat(converter.convertToEntityAttribute(" ")).isEmpty();
    }
}
