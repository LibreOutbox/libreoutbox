// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class PublicResponsesTest {

    @Test
    void given_style_when_buildingPolicy_then_itAllowsExactlyThatStyle() throws Exception {
        // GIVEN
        byte[] digest =
                MessageDigest.getInstance("SHA-256")
                        .digest(PublicResponses.STYLE.getBytes(StandardCharsets.UTF_8));

        // WHEN
        String policy = PublicResponses.PAGE_POLICY;

        // THEN
        assertThat(policy)
                .contains("style-src 'sha256-" + Base64.getEncoder().encodeToString(digest) + "'")
                .startsWith("default-src 'none';")
                .doesNotContain("unsafe-inline")
                .doesNotContain("script-src");
    }

    @Test
    void given_untrustedText_when_page_then_textIsEscapedAndHeadersAreSet() {
        // WHEN
        ResponseEntity<String> page =
                PublicResponses.page(HttpStatus.OK, "<title>", "", "\"><script>alert(1)</script>&");

        // THEN
        assertThat(page.getBody())
                .contains("&lt;title&gt;")
                .contains("&quot;&gt;&lt;script&gt;alert(1)&lt;/script&gt;&amp;")
                .doesNotContain("<script>");
        assertThat(page.getHeaders().getFirst("Referrer-Policy")).isEqualTo("no-referrer");
        assertThat(page.getHeaders().getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(page.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(page.getHeaders().getContentType().toString())
                .isEqualTo("text/html;charset=UTF-8");
    }
}
