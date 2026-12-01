// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PartialNamesTest {

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "{{> footer}}|footer",
                "{{~> footer ~}}|footer",
                "{{#> layout}}x{{/layout}}|layout",
                "{{# > layout title=\"x\"}}x{{/layout}}|layout",
                "{{> \"emails/footer\"}}|emails/footer",
                "{{> 'my-footer' data}}|my-footer",
                "{{> [odd name]}}|odd name",
                "{{> footer.v2 this}}|footer.v2"
            })
    void given_partialCall_when_in_then_theNameIsFound(String source, String name) {
        // GIVEN
        // WHEN
        Set<String> names = PartialNames.in(source);

        // THEN
        assertThat(names).containsExactly(name);
    }

    @Test
    void given_partialBlockAndPlainOutput_when_in_then_onlyRealPartialsAreFound() {
        // GIVEN
        String source = "<p>{{name}} {{#if a}}b{{/if}}</p>{{> @partial-block}}{{> a}}{{> a}}";

        // WHEN
        Set<String> names = PartialNames.in(source, null, "{{> b}}");

        // THEN
        assertThat(names).containsExactly("a", "b");
    }
}
