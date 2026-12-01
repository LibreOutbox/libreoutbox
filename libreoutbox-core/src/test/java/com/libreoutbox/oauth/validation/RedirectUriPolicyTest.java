// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class RedirectUriPolicyTest {

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://claude.ai/api/mcp/auth_callback",
                "https://chatgpt.com/connector_platform_oauth_redirect",
                "http://localhost:3118/callback",
                "http://127.0.0.1/callback",
                "http://[::1]:8080/cb"
            })
    void given_httpsOrLoopback_when_isAllowed_then_true(String uri) {
        // GIVEN
        // WHEN
        boolean allowed = RedirectUriPolicy.isAllowed(uri);

        // THEN
        assertThat(allowed).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://example.com/cb",
                "https://example.com/cb#fragment",
                "https://user@example.com/cb",
                "javascript:alert(1)",
                "cursor://callback",
                "/relative",
                "not a uri"
            })
    void given_insecureOrMalformed_when_isAllowed_then_false(String uri) {
        // GIVEN
        // WHEN
        boolean allowed = RedirectUriPolicy.isAllowed(uri);

        // THEN
        assertThat(allowed).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
        "http://localhost/callback, http://localhost:3118/callback, true",
        "http://127.0.0.1/callback, http://127.0.0.1:50000/callback, true",
        "http://localhost/callback, http://localhost:3118/other, false",
        "https://client.example.com/cb, https://client.example.com:8443/cb, false",
        "https://client.example.com/cb, https://client.example.com/cb, true",
        "https://client.example.com/cb, https://client.example.com/cb?x=1, false"
    })
    void given_registeredUri_when_matches_then_onlyLoopbackPortsMayDiffer(
            String registered, String requested, boolean expected) {
        // GIVEN
        List<String> uris = List.of(registered);

        // WHEN
        boolean matches = RedirectUriPolicy.matches(uris, requested);

        // THEN
        assertThat(matches).isEqualTo(expected);
    }

    @Test
    void given_onlyLoopbackUris_when_isLoopbackOnly_then_true() {
        // GIVEN
        List<String> loopback = List.of("http://localhost/cb", "http://127.0.0.1/cb");
        List<String> mixed = List.of("http://localhost/cb", "https://app.example.com/cb");

        // WHEN
        boolean onlyLoopback = RedirectUriPolicy.isLoopbackOnly(loopback);

        // THEN
        assertThat(onlyLoopback).isTrue();
        assertThat(RedirectUriPolicy.isLoopbackOnly(mixed)).isFalse();
        assertThat(RedirectUriPolicy.host("https://app.example.com/cb"))
                .isEqualTo("app.example.com");
    }
}
