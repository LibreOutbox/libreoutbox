// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.config.TestProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.network.DestinationPolicy;
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WebhookUrlValidatorTest {

    @ParameterizedTest
    @CsvSource({
        "http://example.com/hook, INSECURE_URL",
        "ftp://example.com/hook, INSECURE_URL",
        "https://user:pass@example.com/hook, INVALID",
        "/relative/path, INVALID",
        "'https:// bad url', INVALID",
        "https://127.0.0.1/hook, FORBIDDEN_DESTINATION",
        "https://169.254.169.254/latest/meta-data, FORBIDDEN_DESTINATION",
        "https://[::1]/hook, FORBIDDEN_DESTINATION",
        "https://10.1.2.3/hook, FORBIDDEN_DESTINATION",
        "mailto:someone@example.com, INVALID"
    })
    void given_unsafeUrlAndPrivateNetworksDisallowed_when_validate_then_rejected(
            String url, String code) {
        // GIVEN
        WebhookUrlValidator validator = validator(false);

        // WHEN
        ApiException failure =
                catchThrowableOfType(ApiException.class, () -> validator.validate(url, "url"));

        // THEN
        assertThat(failure.fieldErrors().getFirst().field()).isEqualTo("url");
        assertThat(failure.fieldErrors().getFirst().code()).isEqualTo(code);
    }

    @Test
    void given_tooLongUrl_when_validate_then_rejected() {
        // GIVEN
        String url = "https://example.com/" + "a".repeat(2048);

        // WHEN
        ApiException failure =
                catchThrowableOfType(
                        ApiException.class, () -> validator(true).validate(url, "url"));

        // THEN
        assertThat(failure.fieldErrors().getFirst().code()).isEqualTo("INVALID");
    }

    @Test
    void given_privateNetworksAllowed_when_validateLocalHttp_then_accepted() {
        // WHEN
        URI uri = validator(true).validate("http://127.0.0.1:8080/hook?x=1", "url");

        // THEN
        assertThat(uri.getPort()).isEqualTo(8080);
    }

    private static WebhookUrlValidator validator(boolean allowPrivate) {
        LibreOutboxProperties properties =
                TestProperties.withNetwork(
                        new LibreOutboxProperties.Network(
                                allowPrivate, Duration.ofSeconds(1), Duration.ofSeconds(1)));

        return new WebhookUrlValidator(new DestinationPolicy(properties), properties);
    }
}
