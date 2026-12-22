// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.error;

import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.common.web.PayloadTooLargeException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Maps every failure of a LibreOutbox endpoint to the shared error shape with a stable code.
 * Messages and details only describe the request (never internals); unexpected exceptions are
 * logged with their stack trace and answered with a generic message.
 */
@Slf4j
@RestControllerAdvice(basePackages = "com.libreoutbox")
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class GlobalExceptionHandler {
    private final ErrorResponses errors;

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ErrorResponse> handleApi(ApiException exception, HttpServletRequest request) {
        return respond(
                exception.code(), exception.getMessage(), null, exception.fieldErrors(), request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> handleInvalidBody(
            MethodArgumentNotValidException exception, HttpServletRequest request) {
        return validationFailed(FieldErrors.of(exception), request);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ErrorResponse> handleInvalidParameters(
            HandlerMethodValidationException exception, HttpServletRequest request) {
        return validationFailed(FieldErrors.of(exception), request);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ErrorResponse> handleConstraintViolation(
            ConstraintViolationException exception, HttpServletRequest request) {
        return validationFailed(FieldErrors.of(exception), request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ErrorResponse> handleTypeMismatch(
            MethodArgumentTypeMismatchException exception, HttpServletRequest request) {
        return validationFailed(
                List.of(
                        new FieldErrorResponse(
                                exception.getName(), FieldErrors.INVALID, "has an invalid value")),
                request);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<ErrorResponse> handleMissingParameter(
            MissingServletRequestParameterException exception, HttpServletRequest request) {
        return validationFailed(
                List.of(
                        new FieldErrorResponse(
                                exception.getParameterName(),
                                FieldErrors.REQUIRED,
                                "must be provided")),
                request);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ErrorResponse> handleMissingHeader(
            MissingRequestHeaderException exception, HttpServletRequest request) {
        return badRequest(
                "Required header '" + exception.getHeaderName() + "' is missing.", request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> handleUnreadable(
            HttpMessageNotReadableException exception, HttpServletRequest request) {
        if (PayloadTooLargeException.causedBy(exception)) {
            return respond(ErrorCode.PAYLOAD_TOO_LARGE, request);
        }

        return badRequest("The request body is missing or is not valid JSON.", request);
    }

    @ExceptionHandler(PayloadTooLargeException.class)
    ResponseEntity<ErrorResponse> handlePayloadTooLarge(
            PayloadTooLargeException exception, HttpServletRequest request) {
        return respond(ErrorCode.PAYLOAD_TOO_LARGE, request);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ErrorResponse> handleMediaType(
            HttpMediaTypeNotSupportedException exception, HttpServletRequest request) {
        return respond(ErrorCode.UNSUPPORTED_MEDIA_TYPE, request);
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    ResponseEntity<ErrorResponse> handleNotAcceptable(
            HttpMediaTypeNotAcceptableException exception, HttpServletRequest request) {
        return ResponseEntity.status(ErrorCode.NOT_ACCEPTABLE.status()).build();
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ErrorResponse> handleMethod(
            HttpRequestMethodNotSupportedException exception, HttpServletRequest request) {
        HttpHeaders headers = exception.getHeaders();

        if (!AcceptHeaders.acceptsJson(request)) {
            return ResponseEntity.status(ErrorCode.METHOD_NOT_ALLOWED.status())
                    .headers(headers)
                    .build();
        }

        return ResponseEntity.status(ErrorCode.METHOD_NOT_ALLOWED.status())
                .headers(headers)
                .body(errors.create(ErrorCode.METHOD_NOT_ALLOWED, request));
    }

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    ResponseEntity<ErrorResponse> handleNotFound(Exception exception, HttpServletRequest request) {
        // A missing resource may be requested as an image or a page; a JSON body would fail there.
        if (!AcceptHeaders.acceptsJson(request)) {
            return ResponseEntity.status(ErrorCode.NOT_FOUND.status()).build();
        }

        return respond(ErrorCode.NOT_FOUND, request);
    }

    @ExceptionHandler({AccessDeniedException.class, AuthorizationDeniedException.class})
    ResponseEntity<ErrorResponse> handleAccessDenied(
            RuntimeException exception, HttpServletRequest request) {
        return respond(ErrorCode.FORBIDDEN, request);
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ErrorResponse> handleAuthentication(
            AuthenticationException exception, HttpServletRequest request) {
        return respond(ErrorCode.UNAUTHENTICATED, request);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<ErrorResponse> handleOptimisticLock(
            OptimisticLockingFailureException exception, HttpServletRequest request) {
        return respond(
                ErrorCode.CONFLICT,
                "The resource was changed concurrently. Reload and try again.",
                null,
                List.of(),
                request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ErrorResponse> handleIntegrity(
            DataIntegrityViolationException exception, HttpServletRequest request) {
        log.debug("Data integrity violation: {}", exception.getClass().getName());

        return respond(ErrorCode.CONFLICT, request);
    }

    /** Spring's own status exceptions ({@code ResponseStatusException} and friends). */
    @ExceptionHandler(ErrorResponseException.class)
    ResponseEntity<ErrorResponse> handleStatus(
            ErrorResponseException exception, HttpServletRequest request) {
        return respond(ErrorCode.ofStatus(exception.getStatusCode().value()), request);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> handleUnexpected(
            Exception exception, HttpServletRequest request) {
        log.error("Unexpected error while handling a request", exception);

        return respond(ErrorCode.INTERNAL_ERROR, request);
    }

    private ResponseEntity<ErrorResponse> validationFailed(
            List<FieldErrorResponse> fields, HttpServletRequest request) {
        return respond(
                ErrorCode.VALIDATION_FAILED,
                ErrorCode.VALIDATION_FAILED.defaultMessage(),
                null,
                fields,
                request);
    }

    private ResponseEntity<ErrorResponse> badRequest(String details, HttpServletRequest request) {
        return respond(
                ErrorCode.BAD_REQUEST,
                ErrorCode.BAD_REQUEST.defaultMessage(),
                details,
                List.of(),
                request);
    }

    private ResponseEntity<ErrorResponse> respond(ErrorCode code, HttpServletRequest request) {
        return respond(code, code.defaultMessage(), null, List.of(), request);
    }

    private ResponseEntity<ErrorResponse> respond(
            ErrorCode code,
            String message,
            String details,
            List<FieldErrorResponse> fields,
            HttpServletRequest request) {
        return errors.entity(code, message, details, fields, request);
    }
}
