// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.policy;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.messaging.engine.LinkExtractor;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OneTimeLinkPolicyTest {

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://example.com/reset?token=abc",
                "https://example.com/a?Signature=x&Expires=1",
                "https://example.com/account/reset-password",
                "https://example.com/l/aZ3kP9qLm2Xw8YtR5vB1nC",
                "https://example.com/d?f=report.pdf&k=0f3a9b7c2d1e4f5a6b7c8d9e",
                "https://example.com/magic-link/start"
            })
    void given_tokenLikeLink_when_looksOneTime_then_true(String url) {
        // WHEN
        boolean oneTime = OneTimeLinkPolicy.looksOneTime(url);

        // THEN
        assertThat(oneTime).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://example.com/offer?id=7&utm_source=mail",
                "https://example.com/blog/2026/spring-sale",
                "https://example.com/",
                "not a url with spaces"
            })
    void given_ordinaryLink_when_looksOneTime_then_false(String url) {
        // WHEN
        boolean oneTime = OneTimeLinkPolicy.looksOneTime(url);

        // THEN
        assertThat(oneTime).isFalse();
    }

    @Test
    void given_html_when_extractLinks_then_distinctWebLinksInOrderUpToMax() {
        // GIVEN
        String html =
                "<a href=\"https://b.example/x\">1</a><a href=\"mailto:a@b.c\">m</a>"
                        + "<a href=\"#frag\">f</a><a href=\" https://a.example/ \">2</a>"
                        + "<a href=\"https://b.example/x\">dup</a><a href=\"http://c.example\">3</a>";

        // WHEN
        List<String> all = LinkExtractor.links(html, 10);
        List<String> limited = LinkExtractor.links(html, 1);

        // THEN
        assertThat(all)
                .containsExactly("https://b.example/x", "https://a.example/", "http://c.example");
        assertThat(limited).containsExactly("https://b.example/x");
    }
}
