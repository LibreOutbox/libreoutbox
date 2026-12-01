// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.KeysetCursor;
import com.libreoutbox.common.api.KeysetPages;
import com.libreoutbox.common.api.ListFilters;
import com.libreoutbox.common.api.Pagination;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.PaginationProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.contacts.model.ContactReference;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.sequences.api.dto.RunContactRequest;
import com.libreoutbox.sequences.api.dto.RunResponse;
import com.libreoutbox.sequences.api.dto.RunSummaryResponse;
import com.libreoutbox.sequences.api.dto.SequenceStatsResponse;
import com.libreoutbox.sequences.api.dto.StartRunRequest;
import com.libreoutbox.sequences.api.dto.StepStatsResponse;
import com.libreoutbox.sequences.engine.SequenceEngine;
import com.libreoutbox.sequences.entity.Sequence;
import com.libreoutbox.sequences.entity.SequenceRun;
import com.libreoutbox.sequences.entity.SequenceVersion;
import com.libreoutbox.sequences.mapper.SequenceMapper;
import com.libreoutbox.sequences.model.RunStatus;
import com.libreoutbox.sequences.model.RunStatusCount;
import com.libreoutbox.sequences.model.SequenceStatus;
import com.libreoutbox.sequences.model.StepOutcome;
import com.libreoutbox.sequences.model.StepOutcomeCount;
import com.libreoutbox.sequences.model.TriggerType;
import com.libreoutbox.sequences.repository.SequenceRepository;
import com.libreoutbox.sequences.repository.SequenceRunRepository;
import com.libreoutbox.sequences.repository.SequenceRunStepRepository;
import com.libreoutbox.sequences.repository.SequenceRunWaitRepository;
import com.libreoutbox.sequences.repository.SequenceVersionRepository;
import java.time.Clock;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Runs of sequences: manual starts, listings, details, cancellation and statistics. */
@Service
@RequiredArgsConstructor
public class SequenceRunService {
    static final String CANCELLED_REASON = "cancelled";

    private static final String STARTED_AT = "startedAt";

    private final SequenceRepository sequences;
    private final SequenceVersionRepository versions;
    private final SequenceRunRepository runs;
    private final SequenceRunStepRepository history;
    private final SequenceRunWaitRepository waits;
    private final SequenceEngine engine;
    private final SequenceEnrolment enrolment;
    private final ContactService contacts;
    private final PaginationProperties pagination;
    private final Clock clock;

    /**
     * Starts a run of an active sequence with a {@code MANUAL} trigger for an existing contact.
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown sequence or contact, {@code CONFLICT}
     *     when the sequence is not active, not manually triggered or the reentry policy refuses
     */
    public RunResponse start(UUID workspaceId, UUID sequenceId, StartRunRequest request) {
        Sequence sequence = requireSequence(workspaceId, sequenceId);

        if (sequence.getStatus() != SequenceStatus.ACTIVE) {
            throw ApiException.conflict("The sequence is not active.");
        }

        if (sequence.getTriggerType() != TriggerType.MANUAL) {
            throw ApiException.conflict("Only sequences with a MANUAL trigger can be started.");
        }

        ContactSnapshot contact =
                contacts.resolve(workspaceId, reference(request.contact()), false);
        Map<String, Object> data = request.data() == null ? Map.of() : request.data();
        SequenceRun run =
                enrolment
                        .enrol(workspaceId, sequenceId, contact.id(), Map.of(), null, data)
                        .orElseThrow(() ->
                                ApiException.conflict(
                                        "The contact cannot enter this sequence now (reentry"
                                                + " policy or sequence state)."));

        return detail(workspaceId, run.getId());
    }

    @Transactional(readOnly = true)
    public PageResponse<RunSummaryResponse> list(
            UUID workspaceId, UUID sequenceId, RunStatus status, Integer page, Integer size) {
        requireSequence(workspaceId, sequenceId);
        Pageable pageable = Pagination.of(page, size, KeysetCursor.newestFirst(STARTED_AT));
        Page<SequenceRun> found =
                status == null
                        ? runs.findByWorkspaceIdAndSequenceId(workspaceId, sequenceId, pageable)
                        : runs.findByWorkspaceIdAndSequenceIdAndStatus(
                                workspaceId, sequenceId, status, pageable);
        return PageResponse.of(found, summaries(workspaceId, found.getContent()));
    }

    /**
     * A cursor page of the sequence's runs, newest first; read with ix_sequence_runs_sequence (with
     * a status) or ix_sequence_runs_sequence_started, never counted.
     */
    @Transactional(readOnly = true)
    public PageResponse<RunSummaryResponse> list(
            UUID workspaceId, UUID sequenceId, @Nullable RunStatus status, CursorRequest paging) {
        requireSequence(workspaceId, sequenceId);
        int limit = paging.limit(pagination);
        Specification<SequenceRun> filter =
                ListFilters.inWorkspace(
                        workspaceId,
                        ListFilters.equalTo("sequenceId", sequenceId),
                        ListFilters.equalTo("status", status),
                        paging.after()
                                .map(cursor -> cursor.<SequenceRun>after(STARTED_AT))
                                .orElse(null));
        List<SequenceRun> found =
                runs.findBy(
                        filter,
                        query ->
                                query.sortBy(KeysetCursor.newestFirst(STARTED_AT))
                                        .limit(limit + 1)
                                        .all());
        return KeysetPages.of(
                found,
                limit,
                SequenceRun::getStartedAt,
                SequenceRun::getId,
                summaries(workspaceId, found));
    }

    /** Maps a page of runs with their version numbers and contacts' addresses (two queries). */
    private Function<SequenceRun, RunSummaryResponse> summaries(
            UUID workspaceId, List<SequenceRun> found) {
        Map<UUID, Integer> numbers = versionNumbers(workspaceId, found);
        Map<UUID, ContactSnapshot> contactsById =
                contacts.findAll(
                        workspaceId,
                        found.stream()
                                .map(SequenceRun::getContactId)
                                .filter(Objects::nonNull)
                                .collect(Collectors.toSet()));

        return run -> {
            ContactSnapshot contact =
                    run.getContactId() == null ? null : contactsById.get(run.getContactId());

            return SequenceMapper.toSummary(
                    run, numbers.get(run.getVersionId()), contact == null ? null : contact.email());
        };
    }

    private Map<UUID, Integer> versionNumbers(UUID workspaceId, List<SequenceRun> found) {
        return versions
                .findByWorkspaceIdAndIdIn(
                        workspaceId,
                        found.stream().map(SequenceRun::getVersionId).collect(Collectors.toSet()))
                .stream()
                .collect(
                        Collectors.toMap(
                                SequenceVersion::getId, SequenceVersion::getVersionNumber));
    }

    @Transactional(readOnly = true)
    public RunResponse get(UUID workspaceId, UUID runId) {
        return detail(workspaceId, runId);
    }

    /** Cancels an active or waiting run and deletes its process instance. */
    @Transactional
    public RunResponse cancel(UUID workspaceId, UUID runId) {
        SequenceRun run =
                runs.findLockedByIdAndWorkspaceId(runId, workspaceId)
                        .orElseThrow(() -> ApiException.notFound("Sequence run"));

        if (!run.getStatus().isOpen()) {
            throw ApiException.conflict("The run has already ended.");
        }

        run.end(RunStatus.CANCELLED, CANCELLED_REASON, clock.instant());
        waits.deleteOfRun(workspaceId, runId);
        engine.delete(workspaceId, runId, CANCELLED_REASON);

        return toResponse(run);
    }

    @Transactional(readOnly = true)
    public SequenceStatsResponse stats(UUID workspaceId, UUID sequenceId) {
        requireSequence(workspaceId, sequenceId);
        Map<RunStatus, Long> byStatus = new EnumMap<>(RunStatus.class);

        for (RunStatus status : RunStatus.values()) {
            byStatus.put(status, 0L);
        }

        for (RunStatusCount count : runs.countByStatus(workspaceId, sequenceId)) {
            byStatus.put(count.status(), count.count());
        }

        long total = byStatus.values().stream().mapToLong(Long::longValue).sum();

        return new SequenceStatsResponse(total, byStatus, steps(workspaceId, sequenceId));
    }

    private List<StepStatsResponse> steps(UUID workspaceId, UUID sequenceId) {
        Map<String, List<StepOutcomeCount>> byStep =
                history.countByStepAndOutcome(workspaceId, sequenceId).stream()
                        .collect(
                                Collectors.groupingBy(
                                        StepOutcomeCount::stepKey,
                                        TreeMap::new,
                                        Collectors.toList()));

        return byStep.entrySet().stream()
                .map(entry -> {
                    Map<StepOutcome, Long> outcomes = new EnumMap<>(StepOutcome.class);
                    entry.getValue()
                            .forEach(count ->
                                    outcomes.merge(count.outcome(), count.count(), Long::sum));

                    return new StepStatsResponse(
                            entry.getKey(),
                            entry.getValue().getFirst().type(),
                            outcomes.values().stream().mapToLong(Long::longValue).sum(),
                            outcomes);
                })
                .toList();
    }

    private RunResponse detail(UUID workspaceId, UUID runId) {
        return toResponse(
                runs.findByIdAndWorkspaceId(runId, workspaceId)
                        .orElseThrow(() -> ApiException.notFound("Sequence run")));
    }

    private RunResponse toResponse(SequenceRun run) {
        int version =
                versions.findByIdAndWorkspaceId(run.getVersionId(), run.getWorkspaceId())
                        .map(SequenceVersion::getVersionNumber)
                        .orElse(0);

        return SequenceMapper.toResponse(
                run,
                version,
                history.findByWorkspaceIdAndRunIdOrderBySequenceNumberAsc(
                        run.getWorkspaceId(), run.getId()));
    }

    private Sequence requireSequence(UUID workspaceId, UUID sequenceId) {
        return sequences
                .findByIdAndWorkspaceId(sequenceId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("Sequence"));
    }

    private static ContactReference reference(RunContactRequest contact) {
        return new ContactReference(contact.id(), contact.email(), contact.externalId());
    }
}
