// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.error;

import com.libreoutbox.common.api.dto.ErrorDetail;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.FieldErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Builds and writes the shared {@link ErrorResponse}: for controller advice, for security filters
 * (where advice does not apply) and for the servlet error page. The trace id comes from the logging
 * context that Micrometer Tracing maintains, so clients can quote it in bug reports.
 */
@Component
public class ErrorResponses {
    /** MDC key under which Micrometer Tracing publishes the current trace id. */
    static final String TRACE_ID_KEY = "traceId";

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final Clock clock;

    public ErrorResponses(Clock clock) {
        this.clock = clock;
    }

    public ErrorResponse create(ErrorCode code, HttpServletRequest request) {
        return create(code, code.defaultMessage(), null, List.of(), request.getRequestURI());
    }

    public ErrorResponse create(
            ErrorCode code,
            String message,
            String details,
            List<FieldErrorResponse> fields,
            String path) {
        return new ErrorResponse(
                new ErrorDetail(code.name(), message, details, List.copyOf(fields)),
                clock.instant(),
                path,
                MDC.get(TRACE_ID_KEY));
    }

    public ResponseEntity<ErrorResponse> entity(
            ErrorCode code,
            String message,
            String details,
            List<FieldErrorResponse> fields,
            HttpServletRequest request) {
        return ResponseEntity.status(code.status())
                .contentType(MediaType.APPLICATION_JSON)
                .body(create(code, message, details, fields, request.getRequestURI()));
    }

    /** Writes the error with its default message, for servlet filters. */
    public void write(HttpServletRequest request, HttpServletResponse response, ErrorCode code)
            throws IOException {
        write(request, response, code, code.defaultMessage());
    }

    public void write(
            HttpServletRequest request,
            HttpServletResponse response,
            ErrorCode code,
            String message)
            throws IOException {
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        MAPPER.writeValue(
                response.getOutputStream(),
                create(code, message, null, List.of(), request.getRequestURI()));
    }
}
