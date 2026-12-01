// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.libreoutbox.templates.engine.RendererException.Kind;
import com.libreoutbox.templates.model.RendererItem;
import com.libreoutbox.templates.model.RendererItemResult;
import com.libreoutbox.templates.model.RendererOutput;
import com.libreoutbox.templates.model.RendererRenderRequest;
import com.libreoutbox.templates.model.RendererRenderResponse;
import com.libreoutbox.templates.model.RendererTemplate;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class BatchRendererTest {
    private static final RendererTemplate TEMPLATE =
            new RendererTemplate("Hi", null, "<p>{{name}}</p>", null);

    private final RendererClient client = mock(RendererClient.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final List<List<String>> calls = new ArrayList<>();

    @Test
    void given_moreItemsThanTheBatchSize_when_render_then_theyAreSentInChunksInOrder() {
        // GIVEN
        BatchRenderer renderer = new BatchRenderer(client, 2, 1_000_000, meters);
        answerOk();

        // WHEN
        List<RendererItemResult> results = renderer.render(TEMPLATE, Map.of(), items(5));

        // THEN
        assertThat(results)
                .extracting(RendererItemResult::id)
                .containsExactly("m0", "m1", "m2", "m3", "m4");
        assertThat(calls).extracting(List::size).containsExactly(2, 2, 1);
    }

    @Test
    void given_largeItems_when_render_then_chunksStayBelowTheRequestSize() {
        // GIVEN
        BatchRenderer renderer = new BatchRenderer(client, 500, 70_000, meters);
        answerOk();
        List<RendererItem> items =
                IntStream.range(0, 4)
                        .mapToObj(index ->
                                new RendererItem(
                                        "m" + index, "{\"x\":\"" + "a".repeat(30_000) + "\"}"))
                        .toList();

        // WHEN
        List<RendererItemResult> results = renderer.render(TEMPLATE, Map.of(), items);

        // THEN
        assertThat(results).hasSize(4);
        assertThat(calls).extracting(List::size).containsExactly(2, 2);
    }

    @Test
    void given_batchTimeoutCausedByOneItem_when_render_then_theBatchIsSplitAndOnlyThatItemFails() {
        // GIVEN
        BatchRenderer renderer = new BatchRenderer(client, 500, 1_000_000, meters);
        when(client.render(any()))
                .thenAnswer(invocation -> {
                    RendererRenderRequest request = invocation.getArgument(0);
                    calls.add(ids(request));

                    if (ids(request).contains("m2")) {
                        throw new RendererException(
                                Kind.BATCH_FAILED, 422, "BATCH_TIMEOUT", "m", null, null);
                    }

                    return ok(request);
                });

        // WHEN
        List<RendererItemResult> results = renderer.render(TEMPLATE, Map.of(), items(4));

        // THEN
        assertThat(results)
                .extracting(RendererItemResult::succeeded)
                .containsExactly(true, true, false, true);
        assertThat(results.get(2).error().code()).isEqualTo("BATCH_TIMEOUT");
        assertThat(meters.counter("libreoutbox.renderer.batch.splits").count()).isEqualTo(2);
    }

    @Test
    void given_transientItemFailures_when_render_then_thoseItemsAreRenderedAgain() {
        // GIVEN
        BatchRenderer renderer = new BatchRenderer(client, 500, 1_000_000, meters);
        when(client.render(any()))
                .thenAnswer(invocation -> {
                    RendererRenderRequest request = invocation.getArgument(0);
                    calls.add(ids(request));

                    if (calls.size() == 1) {
                        return new RendererRenderResponse(
                                List.of(
                                        result("m0"),
                                        RendererItemResult.failed(
                                                "m1",
                                                RendererItemResult.BATCH_OUTPUT_LIMIT,
                                                "again")));
                    }

                    return ok(request);
                });

        // WHEN
        List<RendererItemResult> results = renderer.render(TEMPLATE, Map.of(), items(2));

        // THEN
        assertThat(results).allMatch(RendererItemResult::succeeded);
        assertThat(calls).containsExactly(List.of("m0", "m1"), List.of("m1"));
    }

    @Test
    void given_answerMissingAnItem_when_render_then_thatItemFails() {
        // GIVEN
        BatchRenderer renderer = new BatchRenderer(client, 500, 1_000_000, meters);
        when(client.render(any())).thenReturn(new RendererRenderResponse(List.of(result("m0"))));

        // WHEN
        List<RendererItemResult> results = renderer.render(TEMPLATE, Map.of("p", "x"), items(2));

        // THEN
        assertThat(results.get(1).error().code()).isEqualTo("RENDER_FAILED");
    }

    @Test
    void given_unavailableRenderer_when_render_then_theFailureEndsTheCall() {
        // GIVEN
        BatchRenderer renderer = new BatchRenderer(client, 500, 1_000_000, meters);
        when(client.render(any()))
                .thenThrow(new RendererException(Kind.UNAVAILABLE, "RENDERER_UNREACHABLE", "m"));

        // WHEN
        RendererException failure =
                catchThrowableOfType(
                        RendererException.class,
                        () -> renderer.render(TEMPLATE, Map.of(), items(3)));

        // THEN
        assertThat(failure.kind()).isEqualTo(Kind.UNAVAILABLE);
    }

    private void answerOk() {
        when(client.render(any()))
                .thenAnswer(invocation -> {
                    RendererRenderRequest request = invocation.getArgument(0);
                    calls.add(ids(request));

                    return ok(request);
                });
    }

    private static RendererRenderResponse ok(RendererRenderRequest request) {
        return new RendererRenderResponse(
                request.items().stream().map(item -> result(item.id())).toList());
    }

    private static RendererItemResult result(String id) {
        return new RendererItemResult(
                id,
                RendererItemResult.OK,
                new RendererOutput("Hi", null, "<p>x</p>", null),
                List.of(),
                null);
    }

    private static List<String> ids(RendererRenderRequest request) {
        return request.items().stream().map(RendererItem::id).toList();
    }

    private static List<RendererItem> items(int count) {
        return IntStream.range(0, count)
                .mapToObj(index -> new RendererItem("m" + index, "{\"name\":\"n" + index + "\"}"))
                .toList();
    }
}
