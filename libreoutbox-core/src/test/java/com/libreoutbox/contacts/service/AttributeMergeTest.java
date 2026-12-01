// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AttributeMergeTest {

    @Test
    void given_patch_when_merge_then_keysReplacedAddedAndNullRemoves() {
        // GIVEN
        Map<String, Object> current = Map.of("a", 1, "b", Map.of("x", 1, "y", 2), "c", "keep");
        Map<String, Object> patch = new HashMap<>();
        patch.put("a", null);
        patch.put("b", Map.of("x", 9));
        patch.put("d", true);

        // WHEN
        Map<String, Object> merged = AttributeMerge.merge(current, patch);

        // THEN
        assertThat(merged)
                .containsOnlyKeys("b", "c", "d")
                .containsEntry("b", Map.of("x", 9))
                .containsEntry("c", "keep")
                .containsEntry("d", true);
        assertThat(current).containsKey("a");
    }

    @Test
    void given_nullInputs_when_merge_then_emptyOrCopy() {
        // WHEN
        Map<String, Object> fromNothing = AttributeMerge.merge(null, Map.of("a", 1));
        Map<String, Object> withoutPatch = AttributeMerge.merge(Map.of("a", 1), null);

        // THEN
        assertThat(fromNothing).isEqualTo(Map.of("a", 1));
        assertThat(withoutPatch).isEqualTo(Map.of("a", 1));
    }

    @Test
    void given_removalOfMissingKey_when_merge_then_unchanged() {
        // GIVEN
        Map<String, Object> patch = new HashMap<>();
        patch.put("missing", null);

        // WHEN
        Map<String, Object> merged = AttributeMerge.merge(Map.of("a", 1), patch);

        // THEN
        assertThat(merged).isEqualTo(Map.of("a", 1));
    }
}
