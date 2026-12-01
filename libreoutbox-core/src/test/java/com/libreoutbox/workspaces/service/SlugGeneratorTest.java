// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.libreoutbox.workspaces.repository.WorkspaceRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SlugGeneratorTest {

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "Acme Inc.|acme-inc",
                "  Ünïcödé Café |unicode-cafe",
                "!!!|workspace",
                "Hello---World|hello-world",
                "日本|workspace"
            })
    void given_name_when_base_then_urlSafeSlug(String name, String expected) {
        // WHEN
        String slug = SlugGenerator.base(name);

        // THEN
        assertThat(slug).isEqualTo(expected);
    }

    @Test
    void given_veryLongName_when_base_then_truncatedWithoutTrailingDash() {
        // WHEN
        String slug = SlugGenerator.base("a".repeat(99) + " b" + "c".repeat(50));

        // THEN
        assertThat(slug).hasSizeLessThanOrEqualTo(100).doesNotEndWith("-");
    }

    @Test
    void given_takenSlug_when_unique_then_randomSuffixIsAppended() {
        // GIVEN
        WorkspaceRepository workspaces = mock(WorkspaceRepository.class);
        when(workspaces.existsBySlug("acme")).thenReturn(true);
        when(workspaces.existsBySlug(startsWith("acme-"))).thenReturn(false);

        // WHEN
        String slug = new SlugGenerator(workspaces).unique("Acme");

        // THEN
        assertThat(slug).matches("acme-[a-z0-9x]{6}");
    }

    @Test
    void given_freeSlug_when_unique_then_baseIsUsed() {
        // GIVEN
        WorkspaceRepository workspaces = mock(WorkspaceRepository.class);
        when(workspaces.existsBySlug(anyString())).thenReturn(false);

        // WHEN
        String slug = new SlugGenerator(workspaces).unique("Acme");

        // THEN
        assertThat(slug).isEqualTo("acme");
    }
}
