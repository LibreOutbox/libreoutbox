// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.templates.engine.RendererException.Kind;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class RendererErrorsTest {

    @ParameterizedTest
    @CsvSource({
        "422, TEMPLATE_INVALID, TEMPLATE_INVALID",
        "422, BATCH_TIMEOUT, BATCH_FAILED",
        "422, BATCH_RESOURCE_LIMIT, BATCH_FAILED",
        "413, PAYLOAD_TOO_LARGE, BATCH_FAILED",
        "503, RENDERER_BUSY, UNAVAILABLE",
        "500, INTERNAL_ERROR, UNAVAILABLE",
        "401, UNAUTHENTICATED, REJECTED",
        "400, VALIDATION_FAILED, REJECTED"
    })
    void given_errorAnswer_when_from_then_itIsClassified(int status, String code, Kind kind) {
        // GIVEN
        String body =
                "{\"error\":{\"code\":\""
                        + code
                        + "\",\"message\":\"m\",\"templateErrors\":[{\"part\":\"html\","
                        + "\"code\":\"TEMPLATE_SYNTAX_ERROR\",\"message\":\"x\",\"line\":2}]},"
                        + "\"timestamp\":\"t\",\"path\":\"/v1/render\"}";

        // WHEN
        RendererException exception =
                RendererErrors.from(status, "2", body.getBytes(StandardCharsets.UTF_8));

        // THEN
        assertThat(exception.kind()).isEqualTo(kind);
        assertThat(exception.code()).isEqualTo(code);
        assertThat(exception.status()).isEqualTo(status);
        assertThat(exception.templateErrors()).hasSize(kind == Kind.TEMPLATE_INVALID ? 1 : 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"<html>bad gateway</html>", ""})
    void given_bodyWithoutEnvelope_when_from_then_theStatusNamesTheCode(String body) {
        // GIVEN
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);

        // WHEN
        RendererException exception = RendererErrors.from(502, null, bytes);

        // THEN
        assertThat(exception.kind()).isEqualTo(Kind.UNAVAILABLE);
        assertThat(exception.code()).isEqualTo("HTTP_502");
        assertThat(exception.retryAfter()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"1, 1", "7200, 3600", "0, 0"})
    void given_secondsHeader_when_retryAfter_then_itIsParsedAndCapped(String header, long seconds) {
        // GIVEN
        // WHEN
        Duration retryAfter = RendererErrors.retryAfter(header);

        // THEN
        assertThat(retryAfter).isEqualTo(Duration.ofSeconds(seconds));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"-1", "Wed, 21 Oct 2026 07:28:00 GMT"})
    void given_unusableHeader_when_retryAfter_then_itIsIgnored(String header) {
        // GIVEN
        // WHEN
        Duration retryAfter = RendererErrors.retryAfter(header);

        // THEN
        assertThat(retryAfter).isNull();
    }
}
