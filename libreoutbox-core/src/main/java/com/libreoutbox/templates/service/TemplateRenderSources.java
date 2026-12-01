// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.templates.entity.PartialRevision;
import com.libreoutbox.templates.entity.Template;
import com.libreoutbox.templates.entity.TemplateRevision;
import com.libreoutbox.templates.model.RenderSource;
import com.libreoutbox.templates.model.TemplateContent;
import com.libreoutbox.templates.repository.PartialRevisionRepository;
import com.libreoutbox.templates.repository.TemplateRepository;
import com.libreoutbox.templates.repository.TemplateRevisionRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads what the renderer needs in short read-only transactions, so renderer calls never hold a
 * database transaction: a published revision with the partial revisions pinned when it was
 * published (two queries), or a draft with the current revisions of the partials it reaches.
 */
@Component
@RequiredArgsConstructor
public class TemplateRenderSources {
    private final TemplateRepository templates;
    private final TemplateRevisionRepository revisions;
    private final PartialRevisionRepository partialRevisions;
    private final PartialResolver resolver;

    /** A revision with its pinned partials, or empty when it no longer exists. */
    @Transactional(readOnly = true)
    public Optional<RenderSource> revision(UUID workspaceId, UUID revisionId) {
        return revisions.findByIdAndWorkspaceId(revisionId, workspaceId).map(this::source);
    }

    /** The published revision of a template found by key; {@code PRECONDITION_FAILED} otherwise. */
    @Transactional(readOnly = true)
    public RenderSource publishedByKey(UUID workspaceId, String key) {
        return published(
                workspaceId,
                templates
                        .findByWorkspaceIdAndKey(workspaceId, key)
                        .orElseThrow(
                                () -> ApiException.precondition("The template does not exist.")));
    }

    /** The published revision of a template found by id; {@code PRECONDITION_FAILED} otherwise. */
    @Transactional(readOnly = true)
    public RenderSource publishedById(UUID workspaceId, UUID templateId) {
        return published(
                workspaceId,
                templates
                        .findByIdAndWorkspaceId(templateId, workspaceId)
                        .orElseThrow(
                                () -> ApiException.precondition("The template does not exist.")));
    }

    /** A template's draft with the current partials; {@code NOT_FOUND} when it does not exist. */
    @Transactional(readOnly = true)
    public RenderSource draft(UUID workspaceId, UUID templateId) {
        Template template =
                templates
                        .findByIdAndWorkspaceId(templateId, workspaceId)
                        .orElseThrow(() -> ApiException.notFound("Template"));
        TemplateContent content = template.draft();
        Map<String, String> partials = new LinkedHashMap<>();
        resolver.resolve(
                        workspaceId,
                        PartialNames.in(
                                content.subject(),
                                content.preheader(),
                                content.html(),
                                content.text()),
                        null)
                .values()
                .forEach(partial -> partials.put(partial.key(), partial.content()));

        return new RenderSource(template.getId(), null, 0, content.category(), content, partials);
    }

    private RenderSource published(UUID workspaceId, Template template) {
        if (template.getPublishedRevisionId() == null) {
            throw ApiException.precondition("The template has not been published.");
        }

        return revision(workspaceId, template.getPublishedRevisionId())
                .orElseThrow(
                        () -> ApiException.precondition("The template has not been published."));
    }

    private RenderSource source(TemplateRevision revision) {
        Map<String, String> partials = new LinkedHashMap<>();

        if (!revision.getPartialRevisionIds().isEmpty()) {
            for (PartialRevision partial :
                    partialRevisions.findByWorkspaceIdAndIdIn(
                            revision.getWorkspaceId(), revision.getPartialRevisionIds())) {
                partials.put(partial.getKey(), partial.getContent());
            }
        }

        return new RenderSource(
                revision.getTemplateId(),
                revision.getId(),
                revision.getRevisionNumber(),
                revision.getCategory(),
                revision.content(),
                partials);
    }
}
