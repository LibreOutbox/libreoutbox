// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.nio.CharBuffer;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TemplateContextTest {

    @Test
    void given_mixedValues_when_sanitize_then_onlyPlainDataRemains() {
        // GIVEN
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("char", 'x');
        variables.put("builder", CharBuffer.wrap("sb"));
        variables.put("instant", Instant.parse("2026-11-28T10:15:30Z"));
        variables.put("set", Set.of(1));
        variables.put("nullValue", null);
        variables.put("nested", Map.of(1, List.of(true)));

        // WHEN
        Map<String, Object> sanitized = TemplateContext.sanitize(variables);

        // THEN
        assertThat(sanitized)
                .containsEntry("char", "x")
                .containsEntry("builder", "sb")
                .containsEntry("instant", "2026-11-28T10:15:30Z")
                .containsEntry("set", List.of(1))
                .containsEntry("nullValue", null)
                .containsEntry("nested", Map.of("1", List.of(true)));
        assertThat(TemplateContext.sanitize(null)).isEmpty();
    }

    @Test
    void given_selfReferencingMap_when_sanitize_then_rejectedInsteadOfOverflowing() {
        // GIVEN
        Map<String, Object> cyclic = new HashMap<>();
        cyclic.put("self", cyclic);

        // WHEN
        Throwable failure = catchThrowable(() -> TemplateContext.sanitize(cyclic));

        // THEN
        assertThat(failure)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nested too deeply");
    }
}
