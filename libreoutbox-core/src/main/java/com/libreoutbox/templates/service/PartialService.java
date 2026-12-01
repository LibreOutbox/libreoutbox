// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.api.Pagination;
import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.templates.api.dto.CreatePartialRequest;
import com.libreoutbox.templates.api.dto.PartialResponse;
import com.libreoutbox.templates.api.dto.PartialRevisionResponse;
import com.libreoutbox.templates.api.dto.PartialRevisionSummaryResponse;
import com.libreoutbox.templates.api.dto.UpdatePartialRequest;
import com.libreoutbox.templates.entity.Partial;
import com.libreoutbox.templates.entity.PartialReference;
import com.libreoutbox.templates.entity.PartialRevision;
import com.libreoutbox.templates.mapper.PartialMapper;
import com.libreoutbox.templates.model.ReferenceSource;
import com.libreoutbox.templates.model.ValidatedContent;
import com.libreoutbox.templates.repository.PartialRepository;
import com.libreoutbox.templates.repository.PartialRevisionRepository;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Partials and layouts of a workspace. Content is validated by the renderer before it is saved
 * (outside any database transaction), and every content change becomes the next immutable revision.
 * Templates pick partial changes up when they are published again; a partial that a template draft
 * or another partial uses cannot be deleted.
 */
@Service
public class PartialService {
    static final String AUDIT_TARGET = "partial";
    static final String IN_USE = "PARTIAL_IN_USE";

    /** Usages listed in a partial response. */
    static final int MAX_USAGES = 100;

    /** Usages named in the error when a partial in use is deleted. */
    private static final int USAGES_IN_ERROR = 5;

    private final PartialRepository partials;
    private final PartialRevisionRepository revisions;
    private final TemplateSourceValidator validator;
    private final PartialReferences references;
    private final AuditService audit;
    private final TransactionTemplate transaction;

    public PartialService(
            PartialRepository partials,
            PartialRevisionRepository revisions,
            TemplateSourceValidator validator,
            PartialReferences references,
            AuditService audit,
            PlatformTransactionManager transactionManager) {
        this.partials = partials;
        this.revisions = revisions;
        this.validator = validator;
        this.references = references;
        this.audit = audit;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Transactional(readOnly = true)
    public PageResponse<PartialResponse> list(UUID workspaceId, Integer page, Integer size) {
        return list(workspaceId, Pagination.of(page, size, Sort.by(Sort.Direction.ASC, "key")));
    }

    @Transactional(readOnly = true)
    public PageResponse<PartialResponse> list(UUID workspaceId, Pageable pageable) {
        return PageResponse.of(
                partials.findByWorkspaceId(workspaceId, pageable), PartialMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public PartialResponse get(UUID workspaceId, UUID id) {
        Partial partial = require(workspaceId, id);

        return PartialMapper.toResponse(
                partial, references.usages(workspaceId, partial.getKey(), MAX_USAGES));
    }

    public PartialResponse create(UUID workspaceId, CreatePartialRequest request, UUID userId) {
        requireUniqueKey(workspaceId, request.key());
        ValidatedContent validated =
                validator.partial(workspaceId, request.key(), request.content());

        return transaction.execute(status -> {
            requireUniqueKey(workspaceId, request.key());
            // Flushed first: revisions reference the partial by a plain column, which Hibernate's
            // insert ordering does not see as a dependency.
            Partial partial =
                    partials.saveAndFlush(
                            new Partial(
                                    workspaceId,
                                    request.key(),
                                    request.name().trim(),
                                    blankToNull(request.description()),
                                    request.content(),
                                    hash(request.content())));
            revise(partial, 1, request.content(), validated, userId);
            audit.record(workspaceId, "partial.created", AUDIT_TARGET, partial.getId());

            return PartialMapper.toResponse(partials.saveAndFlush(partial), List.of());
        });
    }

    public PartialResponse update(
            UUID workspaceId, UUID id, UpdatePartialRequest request, UUID userId) {
        Partial current = require(workspaceId, id);
        boolean contentChanged =
                request.content() != null
                        && !hash(request.content()).equals(current.getContentHash());
        ValidatedContent validated =
                contentChanged
                        ? validator.partial(workspaceId, current.getKey(), request.content())
                        : null;

        return transaction.execute(status -> {
            Partial partial =
                    partials.findForUpdateByIdAndWorkspaceId(id, workspaceId)
                            .orElseThrow(() -> ApiException.notFound("Partial"));

            if (partial.getVersion() != current.getVersion()) {
                throw ApiException.conflict(
                        "The partial was changed by someone else. Reload it and try again.");
            }

            if (request.name() != null) {
                partial.setName(request.name().trim());
            }

            if (request.description() != null) {
                partial.setDescription(blankToNull(request.description()));
            }

            if (validated != null) {
                revise(
                        partial,
                        partial.getCurrentRevisionNumber() + 1,
                        request.content(),
                        validated,
                        userId);
                audit.record(workspaceId, "partial.revised", AUDIT_TARGET, id);
            }

            return PartialMapper.toResponse(
                    partials.saveAndFlush(partial),
                    references.usages(workspaceId, partial.getKey(), MAX_USAGES));
        });
    }

    /**
     * Deletes a partial that nothing uses; its revisions stay for the published template revisions
     * that pinned them.
     */
    public void delete(UUID workspaceId, UUID id) {
        transaction.executeWithoutResult(status -> {
            Partial partial =
                    partials.findForUpdateByIdAndWorkspaceId(id, workspaceId)
                            .orElseThrow(() -> ApiException.notFound("Partial"));
            requireUnused(workspaceId, partial);
            references.clear(workspaceId, id);
            partials.delete(partial);
            audit.record(workspaceId, "partial.deleted", AUDIT_TARGET, id);
        });
    }

    @Transactional(readOnly = true)
    public PageResponse<PartialRevisionSummaryResponse> revisions(
            UUID workspaceId, UUID id, Pageable pageable) {
        require(workspaceId, id);

        return PageResponse.of(
                revisions.findByWorkspaceIdAndPartialId(workspaceId, id, pageable),
                PartialMapper::toSummary);
    }

    @Transactional(readOnly = true)
    public PartialRevisionResponse revision(UUID workspaceId, UUID id, UUID revisionId) {
        return revisions
                .findByIdAndWorkspaceIdAndPartialId(revisionId, workspaceId, id)
                .map(PartialMapper::toResponse)
                .orElseThrow(() -> ApiException.notFound("Partial revision"));
    }

    private void revise(
            Partial partial, int number, String content, ValidatedContent validated, UUID userId) {
        PartialRevision revision =
                revisions.save(
                        new PartialRevision(partial, number, content, hash(content), userId));
        partial.revise(revision, validated.variables(), validated.directPartials());
        references.replace(
                partial.getWorkspaceId(),
                ReferenceSource.PARTIAL,
                partial.getId(),
                partial.getKey(),
                validated.directPartials());
    }

    private void requireUnused(UUID workspaceId, Partial partial) {
        List<PartialReference> usages =
                references.usages(workspaceId, partial.getKey(), USAGES_IN_ERROR);

        if (!usages.isEmpty()) {
            String names =
                    usages.stream()
                            .map(usage ->
                                    usage.getSourceKind().name().toLowerCase(Locale.ROOT)
                                            + " "
                                            + usage.getSourceName())
                            .collect(Collectors.joining(", "));

            throw new ApiException(
                    ErrorCode.CONFLICT,
                    "The partial is in use.",
                    List.of(new FieldErrorResponse("key", IN_USE, "is used by " + names)));
        }
    }

    private Partial require(UUID workspaceId, UUID id) {
        return partials.findByIdAndWorkspaceId(id, workspaceId)
                .orElseThrow(() -> ApiException.notFound("Partial"));
    }

    private void requireUniqueKey(UUID workspaceId, String key) {
        if (partials.existsByWorkspaceIdAndKey(workspaceId, key)) {
            throw new ApiException(
                    ErrorCode.CONFLICT,
                    "A partial with this key already exists.",
                    List.of(new FieldErrorResponse("key", "DUPLICATE", "is already used")));
        }
    }

    private static String hash(String content) {
        return Hashes.sha256Hex(content);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
