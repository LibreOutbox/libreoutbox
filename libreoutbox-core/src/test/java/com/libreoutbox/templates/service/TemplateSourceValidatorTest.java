// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.templates.engine.RendererClient;
import com.libreoutbox.templates.engine.RendererException;
import com.libreoutbox.templates.model.RendererTemplateError;
import com.libreoutbox.templates.model.RendererValidateRequest;
import com.libreoutbox.templates.model.RendererValidation;
import com.libreoutbox.templates.model.ResolvedPartial;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.model.TemplateContent;
import com.libreoutbox.templates.model.ValidatedContent;
import com.libreoutbox.templates.validation.TemplateContentValidator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class TemplateSourceValidatorTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID FOOTER_REVISION = UUID.randomUUID();

    private final RendererClient renderer = mock(RendererClient.class);
    private final PartialResolver resolver = mock(PartialResolver.class);
    private final TemplateSourceValidator validator =
            new TemplateSourceValidator(renderer, resolver, new TemplateContentValidator());

    @Test
    void given_templateUsingAPartial_when_template_then_exactlyItsPartialsAreSentAndReported() {
        // GIVEN
        TemplateContent content =
                new TemplateContent(
                        TemplateCategory.TRANSACTIONAL, "Hi", null, "<p>x</p>{{> footer}}", null);
        when(resolver.resolve(eq(WORKSPACE), eq(Set.of("footer")), any()))
                .thenReturn(Map.of("footer", footer()));
        when(renderer.validate(any()))
                .thenReturn(
                        new RendererValidation(
                                true, List.of(), List.of("workspace.name"), List.of("footer")));

        // WHEN
        ValidatedContent validated = validator.template(WORKSPACE, content);

        // THEN
        ArgumentCaptor<RendererValidateRequest> request =
                ArgumentCaptor.forClass(RendererValidateRequest.class);
        verify(renderer).validate(request.capture());
        assertThat(request.getValue().partials()).containsOnlyKeys("footer");
        assertThat(validated.variables()).containsExactly("workspace.name");
        assertThat(validated.directPartials()).containsExactly("footer");
        assertThat(validated.used())
                .extracting(ResolvedPartial::revisionId)
                .containsExactly(FOOTER_REVISION);
    }

    @Test
    void given_invalidTemplate_when_template_then_rendererErrorsBecomeFieldErrors() {
        // GIVEN
        TemplateContent content =
                new TemplateContent(TemplateCategory.MARKETING, "Hi", null, "{{{x}}}", null);
        when(resolver.resolve(any(), any(), any())).thenReturn(Map.of());
        when(renderer.validate(any()))
                .thenReturn(
                        new RendererValidation(
                                false,
                                List.of(
                                        new RendererTemplateError(
                                                "html",
                                                null,
                                                "TEMPLATE_UNESCAPED_OUTPUT",
                                                "m",
                                                1,
                                                1)),
                                List.of("x"),
                                List.of()));

        // WHEN
        ApiException failure =
                catchThrowableOfType(
                        ApiException.class, () -> validator.template(WORKSPACE, content));

        // THEN
        assertThat(failure.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
        assertThat(failure.fieldErrors())
                .extracting(FieldErrorResponse::code)
                .containsExactly("TEMPLATE_UNESCAPED_OUTPUT");
    }

    @Test
    void given_marketingTemplateWithoutUnsubscribeLink_when_template_then_itIsRejected() {
        // GIVEN
        TemplateContent content =
                new TemplateContent(TemplateCategory.MARKETING, "Hi", null, "<p>x</p>", null);
        when(resolver.resolve(any(), any(), any())).thenReturn(Map.of());
        when(renderer.validate(any()))
                .thenReturn(new RendererValidation(true, List.of(), List.of(), List.of()));

        // WHEN
        ApiException failure =
                catchThrowableOfType(
                        ApiException.class, () -> validator.template(WORKSPACE, content));

        // THEN
        assertThat(failure.fieldErrors())
                .extracting(FieldErrorResponse::code)
                .containsExactly("UNSUBSCRIBE_URL_REQUIRED");
    }

    @Test
    void given_unavailableRenderer_when_template_then_serviceUnavailable() {
        // GIVEN
        TemplateContent content =
                new TemplateContent(TemplateCategory.TRANSACTIONAL, "Hi", null, "<p>x</p>", null);
        when(resolver.resolve(any(), any(), any())).thenReturn(Map.of());
        when(renderer.validate(any()))
                .thenThrow(
                        new RendererException(
                                RendererException.Kind.UNAVAILABLE, "RENDERER_UNREACHABLE", "m"));

        // WHEN
        ApiException failure =
                catchThrowableOfType(
                        ApiException.class, () -> validator.template(WORKSPACE, content));

        // THEN
        assertThat(failure.code()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
    }

    @Test
    void given_tooManyPartials_when_template_then_rejectedBeforeCallingTheRenderer() {
        // GIVEN
        TemplateContent content =
                new TemplateContent(TemplateCategory.TRANSACTIONAL, "Hi", null, "{{> p0}}", null);
        Map<String, ResolvedPartial> many = new LinkedHashMap<>();
        IntStream.range(0, 101)
                .forEach(index ->
                        many.put(
                                "p" + index,
                                new ResolvedPartial(
                                        "p" + index, UUID.randomUUID(), "x", List.of())));
        when(resolver.resolve(any(), any(), any())).thenReturn(many);

        // WHEN
        ApiException failure =
                catchThrowableOfType(
                        ApiException.class, () -> validator.template(WORKSPACE, content));

        // THEN
        assertThat(failure.fieldErrors())
                .extracting(FieldErrorResponse::code)
                .containsExactly(TemplateSourceValidator.TOO_MANY_PARTIALS);
    }

    @Test
    void given_partialContent_when_partial_then_itIsValidatedAsALayoutWithItsNewContent() {
        // GIVEN
        String content = "<div>{{> @partial-block}}{{> footer}}</div>";
        when(resolver.resolve(eq(WORKSPACE), eq(Set.of("layout")), any()))
                .thenAnswer(invocation -> {
                    ResolvedPartial self = invocation.getArgument(2);

                    return Map.of("layout", self, "footer", footer());
                });
        when(renderer.validate(any()))
                .thenReturn(
                        new RendererValidation(
                                true, List.of(), List.of("a"), List.of("footer", "layout")));

        // WHEN
        ValidatedContent validated = validator.partial(WORKSPACE, "layout", content);

        // THEN
        ArgumentCaptor<RendererValidateRequest> request =
                ArgumentCaptor.forClass(RendererValidateRequest.class);
        verify(renderer).validate(request.capture());
        assertThat(request.getValue().template().html()).isEqualTo("{{#> layout}}{{/layout}}");
        assertThat(request.getValue().partials()).containsEntry("layout", content);
        assertThat(validated.partials()).containsExactly("footer");
        assertThat(validated.directPartials()).containsExactly("footer");
    }

    @Test
    void given_invalidPartial_when_partial_then_errorsAreReportedOnContent() {
        // GIVEN
        when(resolver.resolve(any(), any(), any())).thenReturn(Map.of());
        when(renderer.validate(any()))
                .thenReturn(
                        new RendererValidation(
                                false,
                                List.of(
                                        new RendererTemplateError(
                                                "html",
                                                "footer",
                                                "TEMPLATE_SYNTAX_ERROR",
                                                "m",
                                                3,
                                                2)),
                                List.of(),
                                List.of()));

        // WHEN
        ApiException failure =
                catchThrowableOfType(
                        ApiException.class,
                        () -> validator.partial(WORKSPACE, "footer", "{{#if}}"));

        // THEN
        assertThat(failure.fieldErrors())
                .containsExactly(
                        new FieldErrorResponse(
                                "content", "TEMPLATE_SYNTAX_ERROR", "m", 3, 2, null));
    }

    private static ResolvedPartial footer() {
        return new ResolvedPartial(
                "footer", FOOTER_REVISION, "<p>{{workspace.name}}</p>", List.of());
    }
}
