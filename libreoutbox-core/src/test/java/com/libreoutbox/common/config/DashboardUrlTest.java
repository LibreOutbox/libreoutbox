// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.regex.Pattern;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class DashboardUrlTest {
    private static final Pattern URL = Pattern.compile(LibreOutboxProperties.ABSOLUTE_HTTP_URL);

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://localhost:3000",
                "https://app.example.com",
                "https://example.com/dashboard/",
                "https://app.example.com:8443/lo"
            })
    void given_absoluteHttpUrl_when_validated_then_accepted(String url) {
        // WHEN
        boolean valid = URL.matcher(url).matches();

        // THEN
        assertThat(valid).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "app.example.com",
                "ftp://app.example.com",
                "javascript:alert(1)",
                "https://app.example.com/?next=x",
                "https://app.example.com/#x",
                "https:// example.com"
            })
    void given_otherValue_when_validated_then_rejected(String url) {
        // WHEN
        boolean valid = URL.matcher(url).matches();

        // THEN
        assertThat(valid).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
        "https://app.example.com, https://app.example.com",
        "https://app.example.com/, https://app.example.com",
        "https://example.com/dashboard//, https://example.com/dashboard"
    })
    void given_dashboardUrl_when_baseUrl_then_trailingSlashesAreRemoved(
            String configured, String expected) {
        // GIVEN
        LibreOutboxProperties base = TestProperties.defaults();
        LibreOutboxProperties properties =
                new LibreOutboxProperties(
                        base.publicUrl(),
                        configured,
                        base.roles(),
                        base.identity(),
                        base.security(),
                        base.network(),
                        base.encryption(),
                        base.delivery(),
                        base.sequences(),
                        base.database());

        // WHEN
        String baseUrl = properties.dashboardBaseUrl();

        // THEN
        assertThat(baseUrl).isEqualTo(expected);
    }
}
