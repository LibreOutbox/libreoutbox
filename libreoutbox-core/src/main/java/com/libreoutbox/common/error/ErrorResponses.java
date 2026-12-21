// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.error;

import com.libreoutbox.common.api.dto.ErrorDetail;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.common.web.ApiPaths;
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

    /** Public routes whose next path segment is a credential (a message or webhook token). */
    private static final List<String> TOKEN_ROUTES =
            List.of("/v1/provider-feedback/", "/u/", "/t/o/", "/t/c/").stream()
                    .map(route -> ApiPaths.API + route)
                    .toList();

    private final Clock clock;

    public ErrorResponses(Clock clock) {
        this.clock = clock;
    }

    public ErrorResponse create(ErrorCode code, HttpServletRequest request) {
        return create(code, code.defaultMessage(), null, List.of(), request);
    }

    public ErrorResponse create(
            ErrorCode code,
            String message,
            String details,
            List<FieldErrorResponse> fields,
            HttpServletRequest request) {
        return create(code, message, details, fields, request, request.getRequestURI());
    }

    /**
     * Creates an error for a path other than the request's own URI.
     *
     * @param path the request URI to report, including the servlet context path (the original URI
     *     when the servlet container forwarded to its error page)
     */
    public ErrorResponse create(
            ErrorCode code,
            String message,
            String details,
            List<FieldErrorResponse> fields,
            HttpServletRequest request,
            String path) {
        return new ErrorResponse(
                new ErrorDetail(code.name(), message, details, List.copyOf(fields)),
                clock.instant(),
                safePath(request.getContextPath(), path),
                MDC.get(TRACE_ID_KEY));
    }

    /**
     * Public email URLs carry credentials. Keep only the route in every error representation. A
     * route matches only at the start of the path below the context path, so other paths that
     * merely contain one stay whole.
     */
    static String safePath(String contextPath, String path) {
        if (path == null) {
            return null;
        }

        String route = path.startsWith(contextPath) ? path.substring(contextPath.length()) : path;
        for (String prefix : TOKEN_ROUTES) {
            if (route.startsWith(prefix)) {
                return path.substring(0, path.length() - route.length() + prefix.length())
                        + "[redacted]";
            }
        }

        return path;
    }

    public ResponseEntity<ErrorResponse> entity(
            ErrorCode code,
            String message,
            String details,
            List<FieldErrorResponse> fields,
            HttpServletRequest request) {
        return ResponseEntity.status(code.status())
                .contentType(MediaType.APPLICATION_JSON)
                .body(create(code, message, details, fields, request));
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
                response.getOutputStream(), create(code, message, null, List.of(), request));
    }
}
