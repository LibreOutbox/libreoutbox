// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FeedbackAuthenticityTest {
    private static final String TOKEN = "s3cret-token-value";

    @ParameterizedTest
    @CsvSource({
        "Bearer s3cret-token-value, true",
        "bearer s3cret-token-value, true",
        "Bearer wrong, false",
        "Token s3cret-token-value, false",
        "Basic !!!, false"
    })
    void given_authorizationHeader_when_hasToken_then_matchedInConstantTime(
            String header, boolean expected) {
        // GIVEN
        FeedbackRequest request = request(Map.of("Authorization", List.of(header)));

        // WHEN
        boolean result = FeedbackAuthenticity.hasToken(request, TOKEN);

        // THEN
        assertThat(result).isEqualTo(expected);
    }

    @Test
    void given_basicAuthWithTokenAsPassword_when_hasToken_then_accepted() {
        // GIVEN
        String basic =
                Base64.getEncoder()
                        .encodeToString(("brevo:" + TOKEN).getBytes(StandardCharsets.UTF_8));
        String noColon = Base64.getEncoder().encodeToString(TOKEN.getBytes(StandardCharsets.UTF_8));

        // WHEN
        boolean accepted =
                FeedbackAuthenticity.hasToken(
                        request(Map.of("authorization", List.of("Basic " + basic))), TOKEN);
        boolean rejected =
                FeedbackAuthenticity.hasToken(
                        request(Map.of("authorization", List.of("Basic " + noColon))), TOKEN);
        boolean missing = FeedbackAuthenticity.hasToken(request(Map.of()), TOKEN);

        // THEN
        assertThat(accepted).isTrue();
        assertThat(rejected).isFalse();
        assertThat(missing).isFalse();
    }

    @Test
    void given_sameCanonicalEvent_when_eventId_then_stableAndPrefixed() {
        // WHEN
        String first = FeedbackAuthenticity.eventId("brevo", "{\"a\":1}");
        String second = FeedbackAuthenticity.eventId("brevo", "{\"a\":1}");

        // THEN
        assertThat(first).isEqualTo(second).startsWith("brevo:").hasSize(6 + 64);
        assertThat(FeedbackAuthenticity.eventId("brevo", "{\"a\":2}")).isNotEqualTo(first);
    }

    @Test
    void given_request_when_readingHeadersAndBody_then_caseInsensitiveAndCopied() {
        // GIVEN
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        FeedbackRequest request =
                new FeedbackRequest(Map.of("X-Test", List.of("a"), "X-Empty", List.of()), body);

        // WHEN
        body[0] = 'x';

        // THEN
        assertThat(request.header("x-test")).contains("a");
        assertThat(request.header("x-empty")).isEmpty();
        assertThat(new String(request.body(), StandardCharsets.UTF_8)).isEqualTo("{}");
        assertThat(request.toString()).contains("x-test").doesNotContain("a]");
    }

    private static FeedbackRequest request(Map<String, List<String>> headers) {
        return new FeedbackRequest(headers, new byte[0]);
    }
}
