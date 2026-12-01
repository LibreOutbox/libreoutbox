// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.error;

import com.libreoutbox.common.api.dto.FieldErrorResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.Comparator;
import java.util.List;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

/**
 * Maps Bean Validation failures to field errors with stable public codes. Constraint names are
 * internal; clients only ever see the codes below.
 */
final class FieldErrors {
    static final String REQUIRED = "REQUIRED";
    static final String INVALID = "INVALID";

    private FieldErrors() {}

    static List<FieldErrorResponse> of(MethodArgumentNotValidException exception) {
        return sorted(
                exception.getBindingResult().getFieldErrors().stream()
                        .map(FieldErrors::toFieldError)
                        .toList());
    }

    static List<FieldErrorResponse> of(HandlerMethodValidationException exception) {
        return sorted(
                exception.getParameterValidationResults().stream()
                        .flatMap(result ->
                                result.getResolvableErrors().stream()
                                        .map(error -> toFieldError(result, error)))
                        .toList());
    }

    static List<FieldErrorResponse> of(ConstraintViolationException exception) {
        return sorted(
                exception.getConstraintViolations().stream()
                        .map(FieldErrors::toFieldError)
                        .toList());
    }

    /** Maps Bean Validation constraint names to stable public field codes. */
    static String codeOf(String constraint) {
        if (constraint == null) {
            return INVALID;
        }

        return switch (constraint) {
            case "NotNull", "NotBlank", "NotEmpty" -> REQUIRED;
            case "Size", "Length" -> "LENGTH";
            case "Min", "Max", "Positive", "PositiveOrZero", "DecimalMin", "DecimalMax" -> "RANGE";
            case "Email" -> "EMAIL";
            default -> INVALID;
        };
    }

    private static FieldErrorResponse toFieldError(FieldError error) {
        return new FieldErrorResponse(
                error.getField(), codeOf(error.getCode()), error.getDefaultMessage());
    }

    private static FieldErrorResponse toFieldError(
            ParameterValidationResult result, MessageSourceResolvable error) {
        String[] codes = error.getCodes();
        String constraint = codes == null || codes.length == 0 ? null : constraintName(codes);

        return new FieldErrorResponse(
                result.getMethodParameter().getParameterName(),
                codeOf(constraint),
                error.getDefaultMessage());
    }

    private static FieldErrorResponse toFieldError(ConstraintViolation<?> violation) {
        String annotation =
                violation
                        .getConstraintDescriptor()
                        .getAnnotation()
                        .annotationType()
                        .getSimpleName();

        return new FieldErrorResponse(
                violation.getPropertyPath().toString(), codeOf(annotation), violation.getMessage());
    }

    /**
     * Message codes look like {@code Min.page} or {@code Min}; the constraint is the first part.
     */
    private static String constraintName(String[] codes) {
        String code = codes[codes.length - 1];
        int dot = code.indexOf('.');

        return dot < 0 ? code : code.substring(0, dot);
    }

    private static List<FieldErrorResponse> sorted(List<FieldErrorResponse> errors) {
        return errors.stream()
                .sorted(
                        Comparator.comparing(
                                FieldErrorResponse::field,
                                Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();
    }
}
