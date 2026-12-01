// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HashesAndTokensTest {

    @Test
    void given_value_when_sha256Hex_then_knownDigest() {
        // WHEN
        String digest = Hashes.sha256Hex("abc");

        // THEN
        assertThat(digest)
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void given_digests_when_constantTimeEquals_then_comparesValuesAndRejectsNulls() {
        // WHEN
        boolean same = Hashes.constantTimeEquals("abc", "abc");
        boolean different = Hashes.constantTimeEquals("abc", "abd");
        boolean nullValue = Hashes.constantTimeEquals(null, "abc");

        // THEN
        assertThat(same).isTrue();
        assertThat(different).isFalse();
        assertThat(nullValue).isFalse();
    }

    @Test
    void given_manyTokens_when_generated_then_urlSafeAndUnique() {
        // GIVEN
        Set<String> tokens = new HashSet<>();

        // WHEN
        for (int index = 0; index < 1000; index++) {
            tokens.add(SecureTokens.urlSafe());
        }

        // THEN
        assertThat(tokens)
                .hasSize(1000)
                .allSatisfy(token -> assertThat(token).matches("[A-Za-z0-9_-]{43}"));
    }
}
