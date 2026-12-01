// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.templates.engine.RendererException;
import com.libreoutbox.templates.model.RendererItemError;
import com.libreoutbox.templates.model.RendererTemplateError;
import java.util.List;
import lombok.extern.slf4j.Slf4j;

/** Maps renderer answers to the public error shape (codes stay the renderer's stable codes). */
@Slf4j
final class TemplateErrors {
    static final String UNAVAILABLE_MESSAGE =
            "The template renderer is temporarily unavailable. Try again later.";

    private TemplateErrors() {}

    /**
     * Template problems as field errors: the field is the template part, or {@code field} when
     * given (a partial's {@code content}); {@code self} is the name of the partial being validated,
     * whose own problems carry no {@code partial}.
     */
    static List<FieldErrorResponse> toFieldErrors(
            List<RendererTemplateError> errors, String field, String self) {
        return errors.stream()
                .map(error ->
                        new FieldErrorResponse(
                                field != null ? field : error.part(),
                                error.code(),
                                error.message(),
                                error.line(),
                                error.column(),
                                error.partial() == null || error.partial().equals(self)
                                        ? null
                                        : error.partial()))
                .toList();
    }

    static ApiException invalid(List<FieldErrorResponse> errors) {
        return new ApiException(
                ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.defaultMessage(), errors);
    }

    /** A rendering failure of one recipient (preview, test send, synchronous render). */
    static ApiException renderFailed(RendererItemError error) {
        String code = error == null ? "RENDER_FAILED" : error.code();
        String message = error == null ? "The template could not be rendered." : error.message();

        return new ApiException(
                ErrorCode.VALIDATION_FAILED,
                "The template could not be rendered.",
                List.of(new FieldErrorResponse("template", code, message)));
    }

    /** A renderer failure while validating or rendering on behalf of an API request. */
    static ApiException fromRenderer(RendererException exception) {
        return switch (exception.kind()) {
            case TEMPLATE_INVALID -> invalid(toFieldErrors(exception.templateErrors(), null, null));
            case BATCH_FAILED ->
                    new ApiException(
                            ErrorCode.VALIDATION_FAILED,
                            "The template could not be rendered.",
                            List.of(
                                    new FieldErrorResponse(
                                            "template",
                                            exception.code(),
                                            "Rendering exceeded the renderer's limits.")));
            case REJECTED -> {
                log.error(
                        "The renderer refused a request with {} {}; check"
                                + " libreoutbox.renderer.token and the renderer version",
                        exception.status(),
                        exception.code());

                yield new ApiException(ErrorCode.SERVICE_UNAVAILABLE, UNAVAILABLE_MESSAGE);
            }
            case UNAVAILABLE ->
                    new ApiException(ErrorCode.SERVICE_UNAVAILABLE, UNAVAILABLE_MESSAGE);
        };
    }
}
