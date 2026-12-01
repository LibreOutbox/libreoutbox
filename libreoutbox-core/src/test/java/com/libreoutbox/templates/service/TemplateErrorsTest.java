// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.templates.engine.RendererException;
import com.libreoutbox.templates.engine.RendererException.Kind;
import com.libreoutbox.templates.model.RendererItemError;
import com.libreoutbox.templates.model.RendererTemplateError;
import java.util.List;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TemplateErrorsTest {

    @Test
    void given_errorsInPartAndPartial_when_toFieldErrors_then_positionsAndPartialAreKept() {
        // GIVEN
        List<RendererTemplateError> errors =
                List.of(
                        new RendererTemplateError("html", null, "TEMPLATE_SYNTAX_ERROR", "m", 2, 5),
                        new RendererTemplateError(
                                "html", "footer", "TEMPLATE_UNESCAPED_OUTPUT", "u", 1, 3));

        // WHEN
        List<FieldErrorResponse> fields = TemplateErrors.toFieldErrors(errors, null, null);

        // THEN
        assertThat(fields)
                .containsExactly(
                        new FieldErrorResponse("html", "TEMPLATE_SYNTAX_ERROR", "m", 2, 5, null),
                        new FieldErrorResponse(
                                "html", "TEMPLATE_UNESCAPED_OUTPUT", "u", 1, 3, "footer"));
    }

    @Test
    void given_partialValidation_when_toFieldErrors_then_ownProblemsHaveNoPartialName() {
        // GIVEN
        List<RendererTemplateError> errors =
                List.of(
                        new RendererTemplateError(
                                "html", "footer", "TEMPLATE_SYNTAX_ERROR", "m", 1, 1));

        // WHEN
        List<FieldErrorResponse> fields = TemplateErrors.toFieldErrors(errors, "content", "footer");

        // THEN
        assertThat(fields)
                .extracting(FieldErrorResponse::field, FieldErrorResponse::partial)
                .containsExactly(Tuple.tuple("content", null));
    }

    @ParameterizedTest
    @CsvSource({
        "UNAVAILABLE, SERVICE_UNAVAILABLE",
        "REJECTED, SERVICE_UNAVAILABLE",
        "TEMPLATE_INVALID, VALIDATION_FAILED",
        "BATCH_FAILED, VALIDATION_FAILED"
    })
    void given_rendererFailure_when_fromRenderer_then_itMapsToAPublicCode(
            Kind kind, ErrorCode code) {
        // GIVEN
        RendererException exception = new RendererException(kind, 503, "X", "m", null, null);

        // WHEN
        ApiException mapped = TemplateErrors.fromRenderer(exception);

        // THEN
        assertThat(mapped.code()).isEqualTo(code);
    }

    @Test
    void given_itemError_when_renderFailed_then_theRendererCodeIsTheFieldCode() {
        // GIVEN
        RendererItemError error = new RendererItemError("RENDER_MISSING_VARIABLE", "Missing x");

        // WHEN
        ApiException mapped = TemplateErrors.renderFailed(error);

        // THEN
        assertThat(mapped.fieldErrors())
                .extracting(FieldErrorResponse::code)
                .containsExactly("RENDER_MISSING_VARIABLE");
        assertThat(TemplateErrors.renderFailed(null).fieldErrors())
                .extracting(FieldErrorResponse::code)
                .containsExactly("RENDER_FAILED");
    }
}
