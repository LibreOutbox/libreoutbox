// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class PrivacyProxyPolicyTest {
    @ParameterizedTest
    @ValueSource(
            strings = {
                "Mozilla/5.0",
                " mozilla/5.0 ",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/42.0.2311.135 Safari/537.36 Edge/12.246 Mozilla/5.0"
            })
    void given_prefetchUserAgent_when_isAutomated_then_true(String userAgent) {
        // WHEN
        boolean automated = PrivacyProxyPolicy.isAutomated(userAgent);

        // THEN
        assertThat(automated).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/42.0.2311.135 Safari/537.36 Edge/12.246",
                "Thunderbird/128.0",
                "Mozilla/5.0 (Windows NT 5.1; rv:11.0) Gecko Firefox/11.0 (via ggpht.com GoogleImageProxy)",
                "YahooMailProxy; https://help.yahoo.com/kb/yahoo-mail-proxy-SLN28749.html"
            })
    void given_personUserAgent_when_isAutomated_then_false(String userAgent) {
        // WHEN
        boolean automated = PrivacyProxyPolicy.isAutomated(userAgent);

        // THEN
        assertThat(automated).isFalse();
    }
}
