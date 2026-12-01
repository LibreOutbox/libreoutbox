// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.api.ListFilters;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.templates.api.dto.CreateTemplateRequest;
import com.libreoutbox.templates.api.dto.TemplateResponse;
import com.libreoutbox.templates.api.dto.TemplateRevisionResponse;
import com.libreoutbox.templates.api.dto.TemplateRevisionSummaryResponse;
import com.libreoutbox.templates.api.dto.UpdateTemplateRequest;
import com.libreoutbox.templates.entity.Template;
import com.libreoutbox.templates.entity.TemplateRevision;
import com.libreoutbox.templates.entity.TemplateRevision.ValidatedPublication;
import com.libreoutbox.templates.mapper.TemplateMapper;
import com.libreoutbox.templates.model.ReferenceSource;
import com.libreoutbox.templates.model.ResolvedPartial;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.model.TemplateContent;
import com.libreoutbox.templates.model.ValidatedContent;
import com.libreoutbox.templates.repository.PartialRevisionRepository;
import com.libreoutbox.templates.repository.TemplateRepository;
import com.libreoutbox.templates.repository.TemplateRevisionRepository;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Template drafts and their immutable published revisions. Drafts are validated by the renderer
 * when saved, outside any database transaction; the write that follows checks that the template did
 * not change in between (optimistic version check). Publishing validates the draft again with the
 * current partials and snapshots it as the next revision, pinning those partial revisions, unless
 * content and partial revisions equal the latest revision.
 */
@Service
public class TemplateService {
    static final String AUDIT_TARGET = "template";

    private final TemplateRepository templates;
    private final TemplateRevisionRepository revisions;
    private final PartialRevisionRepository partialRevisions;
    private final TemplateSourceValidator validator;
    private final PartialReferences references;
    private final AuditService audit;
    private final TransactionTemplate transaction;

    public TemplateService(
            TemplateRepository templates,
            TemplateRevisionRepository revisions,
            PartialRevisionRepository partialRevisions,
            TemplateSourceValidator validator,
            PartialReferences references,
            AuditService audit,
            PlatformTransactionManager transactionManager) {
        this.templates = templates;
        this.revisions = revisions;
        this.partialRevisions = partialRevisions;
        this.validator = validator;
        this.references = references;
        this.audit = audit;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Transactional(readOnly = true)
    public PageResponse<TemplateResponse> list(
            UUID workspaceId, TemplateCategory category, Pageable pageable) {
        return list(workspaceId, category, null, pageable);
    }

    /** A page of templates; {@code q} is an exact id or a key prefix. */
    @Transactional(readOnly = true)
    public PageResponse<TemplateResponse> list(
            UUID workspaceId,
            @Nullable TemplateCategory category,
            @Nullable String q,
            Pageable pageable) {
        Specification<Template> filter =
                ListFilters.inWorkspace(
                        workspaceId,
                        ListFilters.equalTo("category", category),
                        ListFilters.idOrKeyPrefix(SearchTerm.of(q).orElse(null), "key"));

        return PageResponse.of(templates.findAll(filter, pageable), TemplateMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public TemplateResponse get(UUID workspaceId, UUID id) {
        return TemplateMapper.toResponse(require(workspaceId, id));
    }

    public TemplateResponse create(UUID workspaceId, CreateTemplateRequest request) {
        requireUniqueKey(workspaceId, request.key());
        TemplateContent content =
                new TemplateContent(
                        request.category(),
                        request.subject(),
                        blankToNull(request.preheader()),
                        request.html(),
                        blankToNull(request.text()));
        ValidatedContent validated = validator.template(workspaceId, content);

        return transaction.execute(status -> {
            requireUniqueKey(workspaceId, request.key());
            Template template = new Template(workspaceId, request.key(), request.name().trim());
            setDraft(template, content, validated);
            templates.save(template);
            references.replace(
                    workspaceId,
                    ReferenceSource.TEMPLATE,
                    template.getId(),
                    template.getKey(),
                    validated.directPartials());

            return TemplateMapper.toResponse(templates.saveAndFlush(template));
        });
    }

    public TemplateResponse update(UUID workspaceId, UUID id, UpdateTemplateRequest request) {
        Template current = require(workspaceId, id);
        TemplateContent content = merge(current.draft(), request);
        boolean contentChanged =
                !TemplateHashes.of(content).equals(current.getDraftHash())
                        || current.getDraftVariables() == null;
        ValidatedContent validated =
                contentChanged ? validator.template(workspaceId, content) : null;

        return transaction.execute(status -> {
            Template template = require(workspaceId, id);
            requireVersion(template, current.getVersion());
            applyKeyAndName(template, request);

            if (validated != null) {
                setDraft(template, content, validated);
                references.replace(
                        workspaceId,
                        ReferenceSource.TEMPLATE,
                        id,
                        template.getKey(),
                        validated.directPartials());
            }

            return TemplateMapper.toResponse(templates.saveAndFlush(template));
        });
    }

    public void delete(UUID workspaceId, UUID id) {
        transaction.executeWithoutResult(status -> {
            templates.delete(require(workspaceId, id));
            references.clear(workspaceId, id);
            audit.record(workspaceId, "template.deleted", AUDIT_TARGET, id);
        });
    }

    /**
     * Publishes the draft as a new revision with the current partials; a no-op when the content and
     * the partial revisions equal the latest revision.
     */
    public TemplateResponse publish(UUID workspaceId, UUID id, UUID publishedBy) {
        Template current = require(workspaceId, id);
        TemplateContent content = current.draft();
        ValidatedContent validated = validator.template(workspaceId, content);
        Set<UUID> pinned = pinned(validated);

        return transaction.execute(status -> {
            Template template =
                    templates
                            .findForUpdateByIdAndWorkspaceId(id, workspaceId)
                            .orElseThrow(() -> ApiException.notFound("Template"));

            if (!template.getDraftHash().equals(current.getDraftHash())) {
                throw ApiException.conflict(
                        "The draft changed while it was being published. Publish again.");
            }

            setDraft(template, content, validated);
            publishRevision(template, content, validated, pinned, publishedBy);

            return TemplateMapper.toResponse(templates.saveAndFlush(template));
        });
    }

    @Transactional(readOnly = true)
    public PageResponse<TemplateRevisionSummaryResponse> revisions(
            UUID workspaceId, UUID id, Pageable pageable) {
        require(workspaceId, id);

        return PageResponse.of(
                revisions.findByWorkspaceIdAndTemplateId(workspaceId, id, pageable),
                TemplateMapper::toSummary);
    }

    @Transactional(readOnly = true)
    public TemplateRevisionResponse revision(UUID workspaceId, UUID id, UUID revisionId) {
        TemplateRevision revision =
                revisions
                        .findByIdAndWorkspaceIdAndTemplateId(revisionId, workspaceId, id)
                        .orElseThrow(() -> ApiException.notFound("Template revision"));

        return TemplateMapper.toResponse(
                revision,
                revision.getPartialRevisionIds().isEmpty()
                        ? List.of()
                        : partialRevisions.findByWorkspaceIdAndIdIn(
                                workspaceId, revision.getPartialRevisionIds()));
    }

    /** The draft content of a template, for previews and test sends. */
    @Transactional(readOnly = true)
    public TemplateContent draft(UUID workspaceId, UUID id) {
        return require(workspaceId, id).draft();
    }

    private void publishRevision(
            Template template,
            TemplateContent content,
            ValidatedContent validated,
            Set<UUID> pinned,
            UUID publishedBy) {
        UUID workspaceId = template.getWorkspaceId();
        Optional<TemplateRevision> latest =
                revisions.findFirstByWorkspaceIdAndTemplateIdOrderByRevisionNumberDesc(
                        workspaceId, template.getId());

        if (latest.isPresent() && sameAs(latest.get(), template.getDraftHash(), pinned)) {
            template.publish(latest.get());

            return;
        }

        int number = latest.map(revision -> revision.getRevisionNumber() + 1).orElse(1);
        TemplateRevision revision =
                revisions.save(
                        new TemplateRevision(
                                template,
                                number,
                                content,
                                template.getDraftHash(),
                                publishedBy,
                                new ValidatedPublication(
                                        validated.variables(), validated.partials(), pinned)));
        template.publish(revision);
        audit.record(workspaceId, "template.published", AUDIT_TARGET, template.getId());
    }

    private static boolean sameAs(TemplateRevision revision, String hash, Set<UUID> pinned) {
        return revision.getContentHash().equals(hash)
                && new HashSet<>(revision.getPartialRevisionIds()).equals(pinned);
    }

    private static Set<UUID> pinned(ValidatedContent validated) {
        Set<UUID> pinned = new LinkedHashSet<>();
        validated.used().stream()
                .map(ResolvedPartial::revisionId)
                .filter(Objects::nonNull)
                .forEach(pinned::add);

        return pinned;
    }

    private static void setDraft(
            Template template, TemplateContent content, ValidatedContent validated) {
        template.setDraft(
                content, TemplateHashes.of(content), validated.variables(), validated.partials());
    }

    private void applyKeyAndName(Template template, UpdateTemplateRequest request) {
        if (request.key() != null && !request.key().equals(template.getKey())) {
            requireUniqueKey(template.getWorkspaceId(), request.key());
            template.setKey(request.key());
            references.rename(template.getWorkspaceId(), template.getId(), request.key());
        }

        if (request.name() != null) {
            template.setName(request.name().trim());
        }
    }

    private static void requireVersion(Template template, long expected) {
        if (template.getVersion() != expected) {
            throw ApiException.conflict(
                    "The template was changed by someone else. Reload it and try again.");
        }
    }

    private Template require(UUID workspaceId, UUID id) {
        return templates
                .findByIdAndWorkspaceId(id, workspaceId)
                .orElseThrow(() -> ApiException.notFound("Template"));
    }

    private void requireUniqueKey(UUID workspaceId, String key) {
        if (templates.existsByWorkspaceIdAndKey(workspaceId, key)) {
            throw new ApiException(
                    ErrorCode.CONFLICT,
                    "A template with this key already exists.",
                    List.of(new FieldErrorResponse("key", "DUPLICATE", "is already used")));
        }
    }

    private static TemplateContent merge(TemplateContent current, UpdateTemplateRequest request) {
        return new TemplateContent(
                request.category() != null ? request.category() : current.category(),
                request.subject() != null ? request.subject() : current.subject(),
                request.preheader() != null
                        ? blankToNull(request.preheader())
                        : current.preheader(),
                request.html() != null ? request.html() : current.html(),
                request.text() != null ? blankToNull(request.text()) : current.text());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
