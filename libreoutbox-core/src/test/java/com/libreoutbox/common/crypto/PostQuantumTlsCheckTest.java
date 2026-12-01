// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import javax.net.ssl.SSLContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class PostQuantumTlsCheckTest {
    static Stream<Arguments> groups() {
        return Stream.of(
                Arguments.of(new String[] {"X25519MLKEM768", "x25519", "secp256r1"}, true),
                Arguments.of(new String[] {"x25519", "x25519mlkem768"}, true),
                Arguments.of(new String[] {"x25519", "secp256r1", "secp384r1"}, false),
                Arguments.of(new String[] {"SecP384r1MLKEM1024"}, false),
                Arguments.of(new String[0], false),
                Arguments.of(null, false));
    }

    @ParameterizedTest
    @MethodSource("groups")
    void given_namedGroups_when_checked_then_onlyTheHybridMlKemGroupCounts(
            String[] namedGroups, boolean expected) {
        // WHEN
        boolean offered = PostQuantumTlsCheck.offersHybridKeyExchange(namedGroups);

        // THEN
        assertThat(offered).isEqualTo(expected);
    }

    @Test
    void given_supportedRuntime_when_readingDefaultTlsGroups_then_hybridKeyExchangeIsOffered()
            throws Exception {
        // WHEN
        String[] defaults = SSLContext.getDefault().getDefaultSSLParameters().getNamedGroups();

        // THEN
        assertThat(PostQuantumTlsCheck.offersHybridKeyExchange(defaults)).isTrue();
    }

    @Test
    void given_runtime_when_reporting_then_doesNotFail() {
        // WHEN
        // THEN
        new PostQuantumTlsCheck().report();
    }
}
