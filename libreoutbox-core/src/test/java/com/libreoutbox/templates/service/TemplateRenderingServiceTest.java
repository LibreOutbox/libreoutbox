// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.templates.config.RendererProperties;
import com.libreoutbox.templates.engine.BatchRenderer;
import com.libreoutbox.templates.engine.RendererException;
import com.libreoutbox.templates.engine.RendererException.Kind;
import com.libreoutbox.templates.model.RenderRequest;
import com.libreoutbox.templates.model.RenderResult;
import com.libreoutbox.templates.model.RenderSource;
import com.libreoutbox.templates.model.RendererItem;
import com.libreoutbox.templates.model.RendererItemResult;
import com.libreoutbox.templates.model.RendererOutput;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.model.TemplateContent;
import com.libreoutbox.templates.repository.TemplateRepository;
import com.libreoutbox.templates.repository.TemplateRevisionRepository;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TemplateRenderingServiceTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID REVISION = UUID.randomUUID();
    private static final RenderSource SOURCE =
            new RenderSource(
                    UUID.randomUUID(),
                    REVISION,
                    2,
                    TemplateCategory.TRANSACTIONAL,
                    new TemplateContent(
                            TemplateCategory.TRANSACTIONAL, "Hi", null, "<p>x</p>", null),
                    Map.of());

    private final TemplateRenderSources sources = mock(TemplateRenderSources.class);
    private final BatchRenderer renderer = mock(BatchRenderer.class);
    private final TemplateVariables variables = mock(TemplateVariables.class);
    private final TemplateRenderingService service =
            new TemplateRenderingService(
                    mock(TemplateRepository.class),
                    mock(TemplateRevisionRepository.class),
                    sources,
                    renderer,
                    variables,
                    properties());

    @BeforeEach
    void variables() {
        when(variables.workspace(any())).thenReturn(Map.of("name", "Acme"));
        when(variables.forSend(anyMap(), any())).thenAnswer(invocation -> Map.of("data", Map.of()));
        when(variables.forSend(any(UUID.class), any())).thenReturn(Map.of("data", Map.of()));
    }

    @Test
    void given_renderedItems_when_renderBatch_then_eachRequestGetsItsEmail() {
        // GIVEN
        RenderRequest first = new RenderRequest(UUID.randomUUID(), Map.of());
        RenderRequest second = new RenderRequest(UUID.randomUUID(), Map.of());
        when(sources.revision(WORKSPACE, REVISION)).thenReturn(Optional.of(SOURCE));
        when(renderer.render(any(), any(), any()))
                .thenAnswer(invocation -> {
                    List<RendererItem> items = invocation.getArgument(2);

                    return List.of(
                            ok(items.get(0).id()),
                            RendererItemResult.failed(
                                    items.get(1).id(), "RENDER_MISSING_VARIABLE", "m"));
                });

        // WHEN
        List<RenderResult> results =
                service.renderBatch(WORKSPACE, REVISION, List.of(first, second));

        // THEN
        assertThat(results.get(0).email().subject()).isEqualTo("Hi Ada");
        assertThat(results.get(0).email().revision()).isEqualTo(2);
        assertThat(results.get(1).errorCode()).isEqualTo("RENDER_MISSING_VARIABLE");
        assertThat(results.get(1).retryable()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
        "UNAVAILABLE, RENDERER_UNAVAILABLE, true",
        "REJECTED, RENDERER_UNAVAILABLE, true",
        "TEMPLATE_INVALID, TEMPLATE_INVALID, false"
    })
    void given_batchFailure_when_renderBatch_then_everyRecipientShareTheOutcome(
            Kind kind, String code, boolean retryable) {
        // GIVEN
        when(sources.revision(WORKSPACE, REVISION)).thenReturn(Optional.of(SOURCE));
        when(renderer.render(any(), any(), any()))
                .thenThrow(
                        new RendererException(kind, 503, "X", "m", Duration.ofSeconds(90), null));

        // WHEN
        List<RenderResult> results =
                service.renderBatch(
                        WORKSPACE,
                        REVISION,
                        List.of(new RenderRequest(UUID.randomUUID(), Map.of())));

        // THEN
        assertThat(results.get(0).errorCode()).isEqualTo(code);
        assertThat(results.get(0).retryable()).isEqualTo(retryable);

        if (retryable) {
            assertThat(results.get(0).retryAfter()).isEqualTo(Duration.ofSeconds(90));
        }
    }

    @Test
    void given_deletedRevision_when_renderBatch_then_theTemplateIsUnavailable() {
        // GIVEN
        when(sources.revision(WORKSPACE, REVISION)).thenReturn(Optional.empty());

        // WHEN
        List<RenderResult> results =
                service.renderBatch(
                        WORKSPACE,
                        REVISION,
                        List.of(new RenderRequest(UUID.randomUUID(), Map.of())));

        // THEN
        assertThat(results.get(0).errorCode()).isEqualTo(RenderResult.TEMPLATE_UNAVAILABLE);
    }

    @Test
    void given_unavailableRenderer_when_renderRevision_then_serviceUnavailable() {
        // GIVEN
        when(sources.revision(WORKSPACE, REVISION)).thenReturn(Optional.of(SOURCE));
        when(renderer.render(any(), any(), any()))
                .thenThrow(new RendererException(Kind.UNAVAILABLE, "RENDERER_UNREACHABLE", "m"));

        // WHEN
        ApiException failure =
                catchThrowableOfType(
                        ApiException.class,
                        () -> service.renderRevision(WORKSPACE, REVISION, Map.of()));

        // THEN
        assertThat(failure.code()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
    }

    private static RendererItemResult ok(String id) {
        return new RendererItemResult(
                id,
                RendererItemResult.OK,
                new RendererOutput("Hi Ada", null, "<p>x</p>", null),
                List.of(),
                null);
    }

    private static RendererProperties properties() {
        return new RendererProperties(
                List.of(URI.create("http://localhost:8090")),
                null,
                Duration.ofSeconds(1),
                Duration.ofSeconds(10),
                Duration.ofSeconds(15),
                500,
                8_388_608,
                3,
                Duration.ofMillis(100),
                Duration.ofSeconds(5),
                5,
                Duration.ofSeconds(30),
                Duration.ofSeconds(30),
                Duration.ofSeconds(30),
                Duration.ofSeconds(10));
    }
}
