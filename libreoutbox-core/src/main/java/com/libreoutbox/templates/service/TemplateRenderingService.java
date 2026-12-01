// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.json.Json;
import com.libreoutbox.templates.config.RendererProperties;
import com.libreoutbox.templates.engine.BatchRenderer;
import com.libreoutbox.templates.engine.RendererException;
import com.libreoutbox.templates.engine.TemplateContext;
import com.libreoutbox.templates.entity.Template;
import com.libreoutbox.templates.entity.TemplateRevision;
import com.libreoutbox.templates.model.RenderRequest;
import com.libreoutbox.templates.model.RenderResult;
import com.libreoutbox.templates.model.RenderSource;
import com.libreoutbox.templates.model.RenderedEmail;
import com.libreoutbox.templates.model.RenderedParts;
import com.libreoutbox.templates.model.RendererItem;
import com.libreoutbox.templates.model.RendererItemResult;
import com.libreoutbox.templates.model.RendererTemplate;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.model.TemplateSummary;
import com.libreoutbox.templates.repository.TemplateRepository;
import com.libreoutbox.templates.repository.TemplateRevisionRepository;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Renders published templates for messaging, sequences and campaigns through the renderer service.
 * Only published revisions are rendered, with the partial revisions pinned when they were
 * published; a missing or unpublished template fails with {@code PRECONDITION_FAILED}, a rendering
 * failure with {@code VALIDATION_FAILED} and an unavailable renderer with {@code
 * SERVICE_UNAVAILABLE}. Renderer calls never run inside a database transaction.
 *
 * <p>{@code variables} holds the top-level names templates use: {@code contact}, {@code data},
 * {@code unsubscribeUrl} and {@code campaign}. {@code workspace} is always set from the workspace.
 * Values must be plain data (maps, lists, strings, numbers, booleans, UUIDs, enums, dates).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TemplateRenderingService {
    private static final String SINGLE_ITEM = "item";

    private final TemplateRepository templates;
    private final TemplateRevisionRepository revisions;
    private final TemplateRenderSources sources;
    private final BatchRenderer renderer;
    private final TemplateVariables variables;
    private final RendererProperties properties;

    /** Renderer results by item id, or the failure of the whole batch. */
    private record BatchOutcome(
            Map<String, RendererItemResult> results, String failureCode, Duration retryAfter) {}

    /** Renders the published revision of the template with the given key. */
    public RenderedEmail render(UUID workspaceId, String templateKey, Map<String, ?> variables) {
        return renderOne(workspaceId, sources.publishedByKey(workspaceId, templateKey), variables);
    }

    /** Renders the published revision of the template with the given id. */
    public RenderedEmail renderById(UUID workspaceId, UUID templateId, Map<String, ?> variables) {
        return renderOne(workspaceId, sources.publishedById(workspaceId, templateId), variables);
    }

    /** Renders a specific revision, for example one pinned when a campaign was launched. */
    public RenderedEmail renderRevision(
            UUID workspaceId, UUID revisionId, Map<String, ?> variables) {
        RenderSource source =
                sources.revision(workspaceId, revisionId)
                        .orElseThrow(() ->
                                ApiException.precondition("The template revision does not exist."));

        return renderOne(workspaceId, source, variables);
    }

    /**
     * Renders a source for one complete variable model (previews and test sends build their own
     * model with sample data).
     */
    public RenderedParts renderParts(RenderSource source, Map<String, ?> model) {
        RendererItem item = item(SINGLE_ITEM, model);
        List<RendererItemResult> results;

        try {
            results = renderer.render(template(source), source.partials(), List.of(item));
        } catch (RendererException exception) {
            throw TemplateErrors.fromRenderer(exception);
        }

        RendererItemResult result = results.get(0);

        if (!result.succeeded()) {
            throw TemplateErrors.renderFailed(result.error());
        }

        return RenderedOutputs.toParts(result.output());
    }

    /**
     * Renders one revision for a batch of recipients, the seam of the delivery worker: messages are
     * grouped by template revision, and the revision is loaded once and rendered in renderer
     * batches of {@code libreoutbox.renderer.batch-size}. A failure of one recipient fails only
     * that result; an unavailable renderer makes every result {@code RENDERER_UNAVAILABLE} (retry
     * later).
     *
     * @return one result per request, in order
     */
    public List<RenderResult> renderBatch(
            UUID workspaceId, UUID revisionId, List<RenderRequest> requests) {
        Optional<RenderSource> source = sources.revision(workspaceId, revisionId);

        if (source.isEmpty()) {
            return requests.stream()
                    .map(request ->
                            new RenderResult(request.id(), null, RenderResult.TEMPLATE_UNAVAILABLE))
                    .toList();
        }

        Map<String, Object> workspace = variables.workspace(workspaceId);
        List<RendererItem> items = new ArrayList<>(requests.size());

        for (RenderRequest request : requests) {
            try {
                items.add(
                        item(
                                request.id().toString(),
                                variables.forSend(workspace, request.variables())));
            } catch (ApiException exception) {
                log.info("Render data of message {} is not plain data", request.id());
            }
        }

        BatchOutcome outcome = renderItems(source.get(), items);

        return requests.stream()
                .map(request -> toResult(source.get(), request.id(), outcome))
                .toList();
    }

    /** Identity and category of a revision (for pinned revisions). */
    @Transactional(readOnly = true)
    public Optional<TemplateCategory> revisionCategory(UUID workspaceId, UUID revisionId) {
        return revisions
                .findByIdAndWorkspaceId(revisionId, workspaceId)
                .map(TemplateRevision::getCategory);
    }

    /** Identity and publication state of a template. */
    @Transactional(readOnly = true)
    public Optional<TemplateSummary> find(UUID workspaceId, UUID templateId) {
        return templates.findByIdAndWorkspaceId(templateId, workspaceId).map(this::summary);
    }

    /** Identity and publication state of a template by key. */
    @Transactional(readOnly = true)
    public Optional<TemplateSummary> findByKey(UUID workspaceId, String templateKey) {
        return templates.findByWorkspaceIdAndKey(workspaceId, templateKey).map(this::summary);
    }

    private BatchOutcome renderItems(RenderSource source, List<RendererItem> items) {
        Map<String, RendererItemResult> byId = new HashMap<>();

        if (items.isEmpty()) {
            return new BatchOutcome(byId, null, null);
        }

        try {
            renderer.render(template(source), source.partials(), items)
                    .forEach(result -> byId.put(result.id(), result));

            return new BatchOutcome(byId, null, null);
        } catch (RendererException exception) {
            log.warn("Rendering a batch of {} failed with {}", items.size(), exception.code());

            return exception.kind() == RendererException.Kind.TEMPLATE_INVALID
                    ? new BatchOutcome(byId, RenderResult.TEMPLATE_INVALID, null)
                    : new BatchOutcome(
                            byId, RenderResult.RENDERER_UNAVAILABLE, retryAfter(exception));
        }
    }

    private RenderResult toResult(RenderSource source, UUID id, BatchOutcome outcome) {
        if (outcome.failureCode() != null) {
            return new RenderResult(id, null, outcome.failureCode(), outcome.retryAfter());
        }

        RendererItemResult result = outcome.results().get(id.toString());

        if (result == null) {
            return new RenderResult(id, null, RenderResult.RENDER_FAILED);
        }

        if (!result.succeeded()) {
            return new RenderResult(
                    id,
                    null,
                    result.error() == null ? RenderResult.RENDER_FAILED : result.error().code());
        }

        return new RenderResult(id, email(source, RenderedOutputs.toParts(result.output())), null);
    }

    private RenderedEmail renderOne(
            UUID workspaceId, RenderSource source, Map<String, ?> callerVariables) {
        return email(source, renderParts(source, variables.forSend(workspaceId, callerVariables)));
    }

    /** At least {@code unavailable-retry-delay}, longer when the renderer asked for it. */
    private Duration retryAfter(RendererException exception) {
        Duration delay = properties.unavailableRetryDelay();
        Duration requested = exception.retryAfter();

        return requested != null && requested.compareTo(delay) > 0 ? requested : delay;
    }

    private static RenderedEmail email(RenderSource source, RenderedParts parts) {
        return new RenderedEmail(
                source.templateId(),
                source.revisionId(),
                source.revisionNumber(),
                source.category(),
                parts.subject(),
                parts.html(),
                parts.text());
    }

    private static RendererTemplate template(RenderSource source) {
        return RendererTemplate.of(source.content());
    }

    /** The item with its data as plain JSON; unsupported values are a validation failure. */
    private static RendererItem item(String id, Map<String, ?> model) {
        try {
            return new RendererItem(id, Json.write(TemplateContext.sanitize(model)));
        } catch (IllegalArgumentException exception) {
            throw ApiException.invalidField("data", "INVALID", "contains unsupported values");
        }
    }

    private TemplateSummary summary(Template template) {
        TemplateRevision published =
                template.getPublishedRevisionId() == null
                        ? null
                        : revisions
                                .findByIdAndWorkspaceId(
                                        template.getPublishedRevisionId(),
                                        template.getWorkspaceId())
                                .orElse(null);

        return new TemplateSummary(
                template.getId(),
                template.getKey(),
                template.getName(),
                template.getCategory(),
                template.getPublishedRevisionId(),
                template.getPublishedRevisionNumber(),
                published == null ? null : published.getCategory());
    }
}
