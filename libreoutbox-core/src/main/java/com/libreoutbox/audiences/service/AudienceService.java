// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.service;

import com.libreoutbox.audiences.api.dto.AudienceContactResponse;
import com.libreoutbox.audiences.api.dto.AudienceResponse;
import com.libreoutbox.audiences.api.dto.CreateAudienceRequest;
import com.libreoutbox.audiences.api.dto.UpdateAudienceRequest;
import com.libreoutbox.audiences.entity.Audience;
import com.libreoutbox.audiences.mapper.AudienceMapper;
import com.libreoutbox.audiences.model.AudienceBatch;
import com.libreoutbox.audiences.model.AudienceSnapshot;
import com.libreoutbox.audiences.repository.AudienceRepository;
import com.libreoutbox.audiences.validation.AudienceDefinitions;
import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.IdCursor;
import com.libreoutbox.common.api.ListFilters;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.PaginationProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.contacts.model.ContactSnapshot;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saved audiences of a workspace. Evaluation (estimates and eligible contacts) lives in {@link
 * AudienceEvaluationService}.
 */
@Service
@RequiredArgsConstructor
public class AudienceService {
    private final AudienceRepository audiences;
    private final AudienceEvaluationService evaluation;
    private final PaginationProperties pagination;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PageResponse<AudienceResponse> list(
            UUID workspaceId, boolean includeArchived, Pageable pageable) {
        return list(workspaceId, null, includeArchived, pageable);
    }

    /** A page of audiences; {@code q} is an exact id or a key prefix. */
    @Transactional(readOnly = true)
    public PageResponse<AudienceResponse> list(
            UUID workspaceId, @Nullable String q, boolean includeArchived, Pageable pageable) {
        Specification<Audience> filter =
                ListFilters.inWorkspace(
                        workspaceId,
                        includeArchived ? null : notArchived(),
                        ListFilters.idOrKeyPrefix(SearchTerm.of(q).orElse(null), "key"));

        return PageResponse.of(audiences.findAll(filter, pageable), AudienceMapper::toResponse);
    }

    private static Specification<Audience> notArchived() {
        return (root, query, cb) -> cb.isNull(root.get("archivedAt"));
    }

    @Transactional
    public AudienceResponse create(UUID workspaceId, CreateAudienceRequest request) {
        AudienceDefinitions.requireValid(request.definition());

        if (audiences.existsByWorkspaceIdAndKey(workspaceId, request.key())) {
            throw ApiException.conflict("An audience with this key already exists.");
        }

        Audience audience =
                audiences.saveAndFlush(
                        new Audience(
                                workspaceId,
                                request.key(),
                                request.name().trim(),
                                blankToNull(request.description()),
                                request.definition()));

        return AudienceMapper.toResponse(audience);
    }

    @Transactional(readOnly = true)
    public AudienceResponse get(UUID workspaceId, UUID audienceId) {
        return AudienceMapper.toResponse(require(workspaceId, audienceId));
    }

    @Transactional
    public AudienceResponse update(
            UUID workspaceId, UUID audienceId, UpdateAudienceRequest request) {
        Audience audience = require(workspaceId, audienceId);

        if (request.key() != null && !request.key().equals(audience.getKey())) {
            requireKeyAvailable(workspaceId, request.key(), audienceId);
            audience.setKey(request.key());
        }

        if (request.name() != null) {
            audience.setName(request.name().trim());
        }

        if (request.description() != null) {
            audience.setDescription(blankToNull(request.description()));
        }

        if (request.definition() != null) {
            AudienceDefinitions.requireValid(request.definition());
            audience.setDefinition(new LinkedHashMap<>(request.definition()));
        }

        if (request.archived() != null) {
            archive(audience, request.archived());
        }

        return AudienceMapper.toResponse(audiences.saveAndFlush(audience));
    }

    /** Deletes the audience; campaigns keep the definition they copied at launch. */
    @Transactional
    public void delete(UUID workspaceId, UUID audienceId) {
        audiences.delete(require(workspaceId, audienceId));
    }

    /**
     * A cursor page of the audience's eligible contacts in id order: evaluation scans the contacts
     * after the cursor until the page is full, every contact was scanned or the per-step scan bound
     * of {@link AudienceEvaluationService#eligibleAfter} is reached, so deep pages cost no more
     * than the first one and nothing is counted. A page may hold fewer contacts than requested
     * (possibly none) and still have a next cursor; the client follows it until there is none.
     */
    @Transactional(readOnly = true)
    public PageResponse<AudienceContactResponse> contacts(
            UUID workspaceId, UUID audienceId, CursorRequest paging) {
        Audience audience = require(workspaceId, audienceId);
        int limit = paging.limit(pagination);
        AudienceBatch batch =
                evaluation.eligibleAfter(
                        workspaceId,
                        audience.getDefinition(),
                        IdCursor.parse(paging.cursor()),
                        limit + 1);
        List<ContactSnapshot> contacts = batch.contacts();
        boolean full = contacts.size() > limit;
        List<ContactSnapshot> page = full ? contacts.subList(0, limit) : contacts;

        return PageResponse.keyset(
                page.stream().map(AudienceMapper::toResponse).toList(),
                limit,
                nextCursor(batch, page, full));
    }

    private static @Nullable String nextCursor(
            AudienceBatch batch, List<ContactSnapshot> page, boolean full) {
        if (full) {
            return IdCursor.encode(page.getLast().id());
        }

        if (batch.done() || batch.cursor() == null) {
            return null;
        }

        return IdCursor.encode(batch.cursor());
    }

    /** The audience for campaigns and scheduled sequences, which copy its definition. */
    @Transactional(readOnly = true)
    public Optional<AudienceSnapshot> find(UUID workspaceId, UUID audienceId) {
        return audiences
                .findByIdAndWorkspaceId(audienceId, workspaceId)
                .map(AudienceMapper::toSnapshot);
    }

    /** Looks an audience up by its key. */
    @Transactional(readOnly = true)
    public Optional<AudienceSnapshot> findByKey(UUID workspaceId, String key) {
        return audiences.findByWorkspaceIdAndKey(workspaceId, key).map(AudienceMapper::toSnapshot);
    }

    private void archive(Audience audience, boolean archived) {
        if (archived && audience.getArchivedAt() == null) {
            audience.setArchivedAt(clock.instant());
        } else if (!archived) {
            audience.setArchivedAt(null);
        }
    }

    private void requireKeyAvailable(UUID workspaceId, String key, UUID audienceId) {
        if (audiences.existsByWorkspaceIdAndKeyAndIdNot(workspaceId, key, audienceId)) {
            throw ApiException.conflict("An audience with this key already exists.");
        }
    }

    private Audience require(UUID workspaceId, UUID audienceId) {
        return audiences
                .findByIdAndWorkspaceId(audienceId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("Audience"));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
