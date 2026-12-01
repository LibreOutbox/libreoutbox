// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SetupCodesTest {

    @Test
    void given_manyGeneratedCodes_when_inspecting_then_unambiguousFormatAndUnique() {
        // GIVEN
        Set<String> codes = new HashSet<>();

        // WHEN
        for (int index = 0; index < 1000; index++) {
            codes.add(SetupCodes.generate());
        }

        // THEN
        assertThat(codes)
                .hasSize(1000)
                .allSatisfy(code ->
                        assertThat(code)
                                .matches("[0-9A-HJKMNP-TV-Z]{4}(-[0-9A-HJKMNP-TV-Z]{4}){2}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"7k3m-q9td-x2pa", " 7K3M Q9TD X2PA ", "7K3MQ9TDX2PA"})
    void given_differentlyTypedCode_when_hashing_then_sameHashAsCanonicalForm(String typed) {
        // WHEN
        String hash = SetupCodes.hash(typed);

        // THEN
        assertThat(hash).isEqualTo(SetupCodes.hash("7K3M-Q9TD-X2PA")).hasSize(64);
    }
}
