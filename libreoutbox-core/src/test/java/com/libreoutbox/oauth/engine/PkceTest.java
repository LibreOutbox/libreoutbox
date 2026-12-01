// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.engine;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class PkceTest {
    private static final String VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";

    @Test
    void given_rfc7636Example_when_challengeOf_then_matchesTheRfc() {
        // GIVEN
        // WHEN
        String challenge = Pkce.challengeOf(VERIFIER);

        // THEN
        assertThat(challenge).isEqualTo("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");
        assertThat(Pkce.isValidChallenge(challenge)).isTrue();
        assertThat(Pkce.matches(VERIFIER, challenge)).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                "short",
                "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXX",
                "with space and more than forty-three characters!!"
            })
    void given_wrongVerifier_when_matches_then_false(String verifier) {
        // GIVEN
        String challenge = Pkce.challengeOf(VERIFIER);

        // WHEN
        boolean matches = Pkce.matches(verifier, challenge);

        // THEN
        assertThat(matches).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"plain-challenge", "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-c+"})
    void given_malformedChallenge_when_isValidChallenge_then_false(String challenge) {
        // GIVEN
        // WHEN
        boolean valid = Pkce.isValidChallenge(challenge);

        // THEN
        assertThat(valid).isFalse();
    }
}
