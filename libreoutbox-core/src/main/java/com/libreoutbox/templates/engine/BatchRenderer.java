// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import com.libreoutbox.templates.engine.RendererException.Kind;
import com.libreoutbox.templates.model.RendererItem;
import com.libreoutbox.templates.model.RendererItemResult;
import com.libreoutbox.templates.model.RendererRenderRequest;
import com.libreoutbox.templates.model.RendererRenderResponse;
import com.libreoutbox.templates.model.RendererTemplate;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Renders a template for any number of recipients through the renderer: recipients are sent in
 * chunks of at most {@code batchSize} items and about {@code maxRequestBytes}; a chunk that exceeds
 * the renderer's time, memory or size limits ({@code BATCH_TIMEOUT}, {@code BATCH_RESOURCE_LIMIT},
 * {@code 413}) is split in halves until the recipient causing it is isolated, which then fails on
 * its own; items the renderer marks as transient ({@code RENDER_BATCH_OUTPUT_LIMIT_EXCEEDED}) are
 * rendered again in a new request. Other renderer failures end the whole call.
 *
 * <p>Metric {@code libreoutbox.renderer.batch.splits} counts split chunks.
 */
public class BatchRenderer {
    /** Fixed JSON overhead per item (keys, quotes, separators). */
    private static final int ITEM_OVERHEAD = 32;

    private final RendererClient client;
    private final int batchSize;
    private final int maxRequestBytes;
    private final Counter splits;

    public BatchRenderer(
            RendererClient client, int batchSize, int maxRequestBytes, MeterRegistry meters) {
        this.client = client;
        this.batchSize = batchSize;
        this.maxRequestBytes = maxRequestBytes;
        this.splits =
                Counter.builder("libreoutbox.renderer.batch.splits")
                        .description("Render batches split to isolate a recipient")
                        .register(meters);
    }

    /**
     * One result per item, in order.
     *
     * @throws RendererException when the renderer is unavailable, refuses the request or finds the
     *     template invalid
     */
    public List<RendererItemResult> render(
            RendererTemplate template, Map<String, String> partials, List<RendererItem> items) {
        List<RendererItemResult> results = new ArrayList<>(items.size());

        for (List<RendererItem> chunk : chunks(items, sizeOf(template, partials))) {
            results.addAll(renderChunk(template, partials, chunk));
        }

        return results;
    }

    private List<List<RendererItem>> chunks(List<RendererItem> items, long fixedBytes) {
        List<List<RendererItem>> chunks = new ArrayList<>();
        List<RendererItem> chunk = new ArrayList<>();
        long bytes = fixedBytes;

        for (RendererItem item : items) {
            long itemBytes = (long) item.id().length() + item.data().length() + ITEM_OVERHEAD;

            if (!chunk.isEmpty()
                    && (chunk.size() >= batchSize || bytes + itemBytes > maxRequestBytes)) {
                chunks.add(chunk);
                chunk = new ArrayList<>();
                bytes = fixedBytes;
            }

            chunk.add(item);
            bytes += itemBytes;
        }

        if (!chunk.isEmpty()) {
            chunks.add(chunk);
        }

        return chunks;
    }

    private List<RendererItemResult> renderChunk(
            RendererTemplate template, Map<String, String> partials, List<RendererItem> chunk) {
        RendererRenderResponse response;

        try {
            response = client.render(new RendererRenderRequest(template, partials, chunk));
        } catch (RendererException exception) {
            if (exception.kind() != Kind.BATCH_FAILED) {
                throw exception;
            }

            return split(template, partials, chunk, exception);
        }

        return retryTransient(template, partials, chunk, inOrder(chunk, response));
    }

    private List<RendererItemResult> split(
            RendererTemplate template,
            Map<String, String> partials,
            List<RendererItem> chunk,
            RendererException exception) {
        if (chunk.size() == 1) {
            return List.of(
                    RendererItemResult.failed(
                            chunk.get(0).id(),
                            exception.code(),
                            "Rendering this recipient exceeded the renderer's limits."));
        }

        splits.increment();
        int half = chunk.size() / 2;

        return Stream.concat(
                        renderChunk(template, partials, chunk.subList(0, half)).stream(),
                        renderChunk(template, partials, chunk.subList(half, chunk.size())).stream())
                .toList();
    }

    private List<RendererItemResult> retryTransient(
            RendererTemplate template,
            Map<String, String> partials,
            List<RendererItem> chunk,
            List<RendererItemResult> results) {
        List<Integer> transientIndexes = new ArrayList<>();

        for (int index = 0; index < results.size(); index++) {
            if (results.get(index).transientFailure()) {
                transientIndexes.add(index);
            }
        }

        if (transientIndexes.isEmpty() || chunk.size() == 1) {
            return results;
        }

        if (transientIndexes.size() == chunk.size()) {
            return split(template, partials, chunk, batchOutputLimit());
        }

        List<RendererItem> again = transientIndexes.stream().map(chunk::get).toList();
        List<RendererItemResult> rendered = renderChunk(template, partials, again);
        List<RendererItemResult> merged = new ArrayList<>(results);

        for (int position = 0; position < transientIndexes.size(); position++) {
            merged.set(transientIndexes.get(position), rendered.get(position));
        }

        return merged;
    }

    /** Results matched to the request items by id, so a reordered answer cannot mix recipients. */
    private static List<RendererItemResult> inOrder(
            List<RendererItem> chunk, RendererRenderResponse response) {
        Map<String, RendererItemResult> byId = new HashMap<>();

        if (response != null && response.items() != null) {
            response.items().forEach(result -> byId.put(result.id(), result));
        }

        return chunk.stream()
                .map(item ->
                        byId.getOrDefault(
                                item.id(),
                                RendererItemResult.failed(
                                        item.id(),
                                        "RENDER_FAILED",
                                        "The renderer returned no result for this recipient.")))
                .toList();
    }

    private static RendererException batchOutputLimit() {
        return new RendererException(
                Kind.BATCH_FAILED,
                RendererItemResult.BATCH_OUTPUT_LIMIT,
                "The batch output exceeded the renderer's limit.");
    }

    private static long sizeOf(RendererTemplate template, Map<String, String> partials) {
        long size = 256;
        size += length(template.subject()) + length(template.preheader());
        size += length(template.html()) + length(template.text());

        for (Map.Entry<String, String> partial : partials.entrySet()) {
            size += partial.getKey().length() + partial.getValue().length() + ITEM_OVERHEAD;
        }

        return size;
    }

    private static long length(String value) {
        return value == null ? 0 : value.length();
    }
}
