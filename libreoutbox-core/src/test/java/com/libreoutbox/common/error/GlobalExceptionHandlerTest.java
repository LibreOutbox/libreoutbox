// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.common.api.dto.ErrorResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

class GlobalExceptionHandlerTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");

    private final GlobalExceptionHandler handler =
            new GlobalExceptionHandler(new ErrorResponses(Clock.fixed(NOW, ZoneOffset.UTC)));
    private final MockHttpServletRequest request =
            new MockHttpServletRequest("POST", "/api/v1/contacts");

    @ParameterizedTest
    @CsvSource({
        "/api/v1/provider-feedback/, token",
        "/api/u/, token",
        "/api/t/o/, token",
        "/api/t/c/, token/3"
    })
    void given_emailLink_when_errorCreated_then_credentialIsOmitted(String route, String value) {
        // GIVEN
        request.setRequestURI(route + value);

        // WHEN
        ErrorResponse response =
                new ErrorResponses(Clock.fixed(NOW, ZoneOffset.UTC))
                        .create(ErrorCode.BAD_REQUEST, request);

        // THEN
        assertThat(response.path()).isEqualTo(route + "[redacted]");
    }

    @Test
    void given_contextPath_when_emailLinkErrorCreated_then_credentialIsOmitted() {
        // WHEN
        String path = ErrorResponses.safePath("/outbox", "/outbox/api/u/token");

        // THEN
        assertThat(path).isEqualTo("/outbox/api/u/[redacted]");
    }

    @ParameterizedTest
    @CsvSource({
        "/api/v1/contacts/u/2",
        "/api/v1/templates/t/o/welcome",
        "/other/api/u/token",
        "/u/token"
    })
    void given_pathOnlyContainingEmailRoute_when_errorCreated_then_pathIsKept(String path) {
        // WHEN
        String safe = ErrorResponses.safePath("", path);

        // THEN
        assertThat(safe).isEqualTo(path);
    }

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @ParameterizedTest
    @CsvSource({
        "NotNull,REQUIRED",
        "NotBlank,REQUIRED",
        "Size,LENGTH",
        "Max,RANGE",
        "Email,EMAIL",
        "Pattern,INVALID"
    })
    void given_constraintName_when_mapped_then_stableCode(String constraint, String code) {
        // WHEN
        String mapped = FieldErrors.codeOf(constraint);

        // THEN
        assertThat(mapped).isEqualTo(code);
        assertThat(FieldErrors.codeOf(null)).isEqualTo("INVALID");
    }

    @Test
    void given_unexpectedException_when_handled_then_genericInternalErrorWithoutDetails() {
        // WHEN
        ResponseEntity<ErrorResponse> response =
                handler.handleUnexpected(new IllegalStateException("db password=hunter2"), request);

        // THEN
        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody().error().message())
                .doesNotContain("hunter2")
                .isEqualTo(ErrorCode.INTERNAL_ERROR.defaultMessage());
        assertThat(response.getBody().error().details()).isNull();
    }

    @Test
    void given_concurrencyAndIntegrityFailures_when_handled_then_conflict() {
        // WHEN
        var optimistic =
                handler.handleOptimisticLock(new OptimisticLockingFailureException("x"), request);
        var integrity =
                handler.handleIntegrity(
                        new DataIntegrityViolationException("constraint uq_users_email"), request);

        // THEN
        assertThat(optimistic.getBody().error().code()).isEqualTo("CONFLICT");
        assertThat(integrity.getBody().error().code()).isEqualTo("CONFLICT");
        assertThat(integrity.getBody().error().message()).doesNotContain("uq_users_email");
    }

    @Test
    void given_apiException_when_handled_then_codeStatusFieldsPathAndTimestampAreSet() {
        // GIVEN
        MDC.put(ErrorResponses.TRACE_ID_KEY, "abc123");

        // WHEN
        var response =
                handler.handleApi(
                        ApiException.invalidField("email", "TAKEN", "is already registered"),
                        request);

        // THEN
        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody().error().fields())
                .singleElement()
                .satisfies(error -> assertThat(error.code()).isEqualTo("TAKEN"));
        assertThat(response.getBody().path()).isEqualTo("/api/v1/contacts");
        assertThat(response.getBody().timestamp()).isEqualTo(NOW);
        assertThat(response.getBody().traceId()).isEqualTo("abc123");
    }

    @Test
    void given_responseStatusException_when_handled_then_codeOfStatus() {
        // WHEN
        var response =
                handler.handleStatus(
                        new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE), request);

        // THEN
        assertThat(response.getStatusCode().value()).isEqualTo(503);
        assertThat(response.getBody().error().code()).isEqualTo("SERVICE_UNAVAILABLE");
    }

    @ParameterizedTest
    @CsvSource({
        "400,BAD_REQUEST",
        "401,UNAUTHENTICATED",
        "403,FORBIDDEN",
        "404,NOT_FOUND",
        "405,METHOD_NOT_ALLOWED",
        "406,NOT_ACCEPTABLE",
        "409,CONFLICT",
        "410,NOT_FOUND",
        "412,PRECONDITION_FAILED",
        "413,PAYLOAD_TOO_LARGE",
        "415,UNSUPPORTED_MEDIA_TYPE",
        "418,BAD_REQUEST",
        "429,RATE_LIMITED",
        "502,INTERNAL_ERROR",
        "503,SERVICE_UNAVAILABLE"
    })
    void given_httpStatus_when_ofStatus_then_genericCode(int status, ErrorCode code) {
        // WHEN
        ErrorCode mapped = ErrorCode.ofStatus(status);

        // THEN
        assertThat(mapped).isEqualTo(code);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "|true",
                "application/json|true",
                "application/problem+json|true",
                "*/*|true",
                "text/html|false",
                "image/png;q=1, application/json;q=0|false",
                "not a media type|false"
            })
    void given_acceptHeader_when_acceptsJson_then_expected(String accept, boolean expected) {
        // GIVEN
        if (accept != null) {
            request.addHeader("Accept", accept);
        }

        // WHEN
        boolean accepts = AcceptHeaders.acceptsJson(request);

        // THEN
        assertThat(accepts).isEqualTo(expected);
    }
}
