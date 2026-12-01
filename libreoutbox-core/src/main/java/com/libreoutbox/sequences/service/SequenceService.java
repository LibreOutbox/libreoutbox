// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.api.ListFilters;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.json.Json;
import com.libreoutbox.sequences.api.dto.CreateSequenceRequest;
import com.libreoutbox.sequences.api.dto.SequenceResponse;
import com.libreoutbox.sequences.api.dto.SequenceValidationResponse;
import com.libreoutbox.sequences.api.dto.SequenceVersionResponse;
import com.libreoutbox.sequences.api.dto.UpdateSequenceRequest;
import com.libreoutbox.sequences.engine.ScheduleCalculator;
import com.libreoutbox.sequences.engine.SequenceEngine;
import com.libreoutbox.sequences.entity.Sequence;
import com.libreoutbox.sequences.entity.SequenceVersion;
import com.libreoutbox.sequences.mapper.SequenceMapper;
import com.libreoutbox.sequences.model.DefinitionProblem;
import com.libreoutbox.sequences.model.RunStatus;
import com.libreoutbox.sequences.model.SequenceArchivedEvent;
import com.libreoutbox.sequences.model.SequenceDefinition;
import com.libreoutbox.sequences.model.SequenceStatus;
import com.libreoutbox.sequences.model.TriggerDefinition;
import com.libreoutbox.sequences.model.TriggerType;
import com.libreoutbox.sequences.repository.SequenceRepository;
import com.libreoutbox.sequences.repository.SequenceRunRepository;
import com.libreoutbox.sequences.repository.SequenceRunWaitRepository;
import com.libreoutbox.sequences.repository.SequenceVersionRepository;
import com.libreoutbox.sequences.validation.SequenceDefinitionValidator;
import com.libreoutbox.sequences.validation.SequenceReferences;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sequence drafts, their immutable published versions and their lifecycle (publish, pause, resume,
 * archive). Every method takes the workspace id and never touches another workspace.
 */
@Service
@RequiredArgsConstructor
public class SequenceService {
    static final String AUDIT_TARGET = "sequence";
    static final String ARCHIVED_REASON = "sequence-archived";

    private final SequenceRepository sequences;
    private final SequenceVersionRepository versions;
    private final SequenceRunRepository runs;
    private final SequenceRunWaitRepository waits;
    private final SequenceEngine engine;
    private final ApplicationEventPublisher events;
    private final SequenceDefinitionValidator validator;
    private final SequenceReferences references;
    private final AuditService audit;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PageResponse<SequenceResponse> list(
            UUID workspaceId, SequenceStatus status, Pageable pageable) {
        return list(workspaceId, status, null, pageable);
    }

    /** A page of sequences; {@code q} is an exact id or a key prefix. */
    @Transactional(readOnly = true)
    public PageResponse<SequenceResponse> list(
            UUID workspaceId,
            @Nullable SequenceStatus status,
            @Nullable String q,
            Pageable pageable) {
        Specification<Sequence> filter =
                ListFilters.inWorkspace(
                        workspaceId,
                        ListFilters.equalTo("status", status),
                        ListFilters.idOrKeyPrefix(SearchTerm.of(q).orElse(null), "key"));

        return PageResponse.of(sequences.findAll(filter, pageable), SequenceMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public SequenceResponse get(UUID workspaceId, UUID id) {
        return SequenceMapper.toResponse(require(workspaceId, id));
    }

    @Transactional
    public SequenceResponse create(UUID workspaceId, CreateSequenceRequest request) {
        requireUniqueKey(workspaceId, request.key());
        requireValid(validator.validate(request.definition()));
        Sequence sequence =
                new Sequence(
                        workspaceId,
                        request.key(),
                        request.name().trim(),
                        blankToNull(request.description()));
        sequence.setDraft(request.definition(), hash(request.definition()));

        return SequenceMapper.toResponse(sequences.saveAndFlush(sequence));
    }

    @Transactional
    public SequenceResponse update(UUID workspaceId, UUID id, UpdateSequenceRequest request) {
        Sequence sequence = requireLocked(workspaceId, id);
        requireNotArchived(sequence);

        if (request.key() != null && !request.key().equals(sequence.getKey())) {
            requireUniqueKey(workspaceId, request.key());
            sequence.setKey(request.key());
        }

        if (request.name() != null) {
            sequence.setName(request.name().trim());
        }

        if (request.description() != null) {
            sequence.setDescription(blankToNull(request.description()));
        }

        if (request.definition() != null) {
            requireValid(validator.validate(request.definition()));
            sequence.setDraft(request.definition(), hash(request.definition()));
        }

        return SequenceMapper.toResponse(sequences.saveAndFlush(sequence));
    }

    /**
     * Archives the sequence and cancels its open runs; their process instances are deleted after
     * commit ({@link SequenceArchivedEvent}). Repeated calls change nothing.
     */
    @Transactional
    public void delete(UUID workspaceId, UUID id) {
        Sequence sequence = requireLocked(workspaceId, id);

        if (sequence.getStatus() == SequenceStatus.ARCHIVED) {
            return;
        }

        sequence.setStatus(SequenceStatus.ARCHIVED);
        sequence.schedule(null);
        runs.endOpenOfSequence(
                workspaceId,
                id,
                RunStatus.OPEN,
                RunStatus.CANCELLED,
                ARCHIVED_REASON,
                clock.instant());
        waits.deleteOfSequence(workspaceId, id);
        events.publishEvent(new SequenceArchivedEvent(workspaceId, id));
        audit.record(workspaceId, "sequence.deleted", AUDIT_TARGET, id);
    }

    /** Validates a definition without saving it; missing references are warnings. */
    @Transactional(readOnly = true)
    public SequenceValidationResponse validate(UUID workspaceId, SequenceDefinition definition) {
        List<DefinitionProblem> errors = validator.validate(definition);
        List<DefinitionProblem> warnings = references.check(workspaceId, definition);

        return new SequenceValidationResponse(
                errors.isEmpty(),
                SequenceMapper.toResponses(errors),
                SequenceMapper.toResponses(warnings));
    }

    /**
     * Publishes the draft (a new version unless it equals the latest one) and activates the
     * sequence. A new version is compiled to BPMN and deployed to the engine (tenant: the
     * workspace) in the same transaction. Runs already started continue on the version they started
     * with.
     */
    @Transactional
    public SequenceResponse publish(UUID workspaceId, UUID id, UUID publishedBy) {
        Sequence sequence = requireLocked(workspaceId, id);
        requireNotArchived(sequence);
        List<DefinitionProblem> problems = new ArrayList<>(validator.validate(sequence.getDraft()));
        problems.addAll(references.check(workspaceId, sequence.getDraft()));
        requireValid(problems);

        Optional<SequenceVersion> latest =
                versions.findFirstByWorkspaceIdAndSequenceIdOrderByVersionNumberDesc(
                        workspaceId, id);
        SequenceVersion version =
                latest.filter(candidate ->
                                candidate.getDefinitionHash().equals(sequence.getDraftHash()))
                        .orElseGet(() ->
                                newVersion(
                                        sequence,
                                        latest.map(SequenceVersion::getVersionNumber).orElse(0) + 1,
                                        publishedBy));
        sequence.publish(version);
        sequence.schedule(nextFire(version.getDefinition().trigger(), clock.instant()));
        audit.record(workspaceId, "sequence.published", AUDIT_TARGET, id);

        return SequenceMapper.toResponse(sequences.saveAndFlush(sequence));
    }

    private SequenceVersion newVersion(Sequence sequence, int number, UUID publishedBy) {
        String processDefinitionId =
                engine.deploy(
                        sequence.getWorkspaceId(),
                        sequence.getId(),
                        sequence.getKey(),
                        number,
                        sequence.getDraft());

        return versions.save(
                new SequenceVersion(sequence, number, publishedBy, processDefinitionId));
    }

    /** Stops enrolling contacts; existing runs continue. */
    @Transactional
    public SequenceResponse pause(UUID workspaceId, UUID id) {
        Sequence sequence = requireLocked(workspaceId, id);

        if (sequence.getStatus() != SequenceStatus.ACTIVE) {
            throw ApiException.conflict("Only an active sequence can be paused.");
        }

        sequence.setStatus(SequenceStatus.PAUSED);
        sequence.schedule(null);

        return SequenceMapper.toResponse(sequences.saveAndFlush(sequence));
    }

    /** Enrols contacts again; schedules continue from now (missed fires are skipped). */
    @Transactional
    public SequenceResponse resume(UUID workspaceId, UUID id) {
        Sequence sequence = requireLocked(workspaceId, id);

        if (sequence.getStatus() != SequenceStatus.PAUSED) {
            throw ApiException.conflict("Only a paused sequence can be resumed.");
        }

        SequenceVersion version =
                versions.findByIdAndWorkspaceId(sequence.getPublishedVersionId(), workspaceId)
                        .orElseThrow(() -> ApiException.conflict("The sequence is not published."));
        sequence.setStatus(SequenceStatus.ACTIVE);
        sequence.schedule(nextFire(version.getDefinition().trigger(), clock.instant()));

        return SequenceMapper.toResponse(sequences.saveAndFlush(sequence));
    }

    @Transactional(readOnly = true)
    public PageResponse<SequenceVersionResponse> versions(
            UUID workspaceId, UUID id, Pageable pageable) {
        require(workspaceId, id);

        return PageResponse.of(
                versions.findByWorkspaceIdAndSequenceId(workspaceId, id, pageable),
                SequenceMapper::toResponse);
    }

    Sequence require(UUID workspaceId, UUID id) {
        return sequences
                .findByIdAndWorkspaceId(id, workspaceId)
                .orElseThrow(() -> ApiException.notFound("Sequence"));
    }

    private Sequence requireLocked(UUID workspaceId, UUID id) {
        return sequences
                .findForUpdateByIdAndWorkspaceId(id, workspaceId)
                .orElseThrow(() -> ApiException.notFound("Sequence"));
    }

    private static void requireNotArchived(Sequence sequence) {
        if (sequence.getStatus() == SequenceStatus.ARCHIVED) {
            throw ApiException.conflict("An archived sequence cannot be changed.");
        }
    }

    private void requireUniqueKey(UUID workspaceId, String key) {
        if (sequences.existsByWorkspaceIdAndKey(workspaceId, key)) {
            throw new ApiException(
                    ErrorCode.CONFLICT,
                    "A sequence with this key already exists.",
                    List.of(new FieldErrorResponse("key", "DUPLICATE", "is already used")));
        }
    }

    /** Throws {@code VALIDATION_FAILED} with one {@code definition.<path>} field per problem. */
    static void requireValid(List<DefinitionProblem> problems) {
        if (problems.isEmpty()) {
            return;
        }

        List<FieldErrorResponse> fields =
                problems.stream()
                        .map(problem ->
                                new FieldErrorResponse(
                                        problem.path().isEmpty()
                                                ? "definition"
                                                : "definition." + problem.path(),
                                        "INVALID",
                                        problem.message()))
                        .toList();

        throw new ApiException(
                ErrorCode.VALIDATION_FAILED, "The sequence definition is invalid.", fields);
    }

    private static Instant nextFire(TriggerDefinition trigger, Instant now) {
        if (trigger.type() != TriggerType.SCHEDULE) {
            return null;
        }

        return ScheduleCalculator.next(trigger.cron(), trigger.timezone(), now).orElse(null);
    }

    private static String hash(SequenceDefinition definition) {
        return Hashes.sha256Hex(Json.write(definition));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
