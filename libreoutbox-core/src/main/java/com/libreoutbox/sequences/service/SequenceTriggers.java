// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import com.libreoutbox.events.model.EventRecorded;
import com.libreoutbox.sequences.engine.SequenceEngine;
import com.libreoutbox.sequences.entity.SequenceRunWait;
import com.libreoutbox.sequences.model.SequenceStatus;
import com.libreoutbox.sequences.model.TriggerType;
import com.libreoutbox.sequences.repository.SequenceRepository;
import com.libreoutbox.sequences.repository.SequenceRunRepository;
import com.libreoutbox.sequences.repository.SequenceRunWaitRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Reacts to recorded events of contacts: resumes the contacts' runs waiting for them, then enrols
 * the contacts in every active sequence triggered by them. Waiting runs are found in LibreOutbox's
 * own index ({@code sequence_run_waits}), so the engine is only addressed for runs that actually
 * wait.
 *
 * <p>Two steps: {@link #match} finds the work for a batch of events with one query per workspace
 * and event name (triggered sequences, and waits of all the batch's contacts), in the recording
 * transaction; {@link #apply} then resumes and enrols after commit, each unit in its own
 * transaction, so one failing run or sequence does not affect the others. A delivery batch of
 * hundreds of {@code email.sent} events thus costs two queries instead of two transactions per
 * event, and events nothing reacts to cost no extra transaction at all.
 */
@Slf4j
@Component
public class SequenceTriggers {
    /** Contacts per waits query (bounds the {@code in} list). */
    static final int CONTACTS_PER_QUERY = 500;

    private final SequenceRepository sequences;
    private final SequenceRunRepository runs;
    private final SequenceRunWaitRepository waits;
    private final SequenceEnrolment enrolment;
    private final SequenceEngine engine;
    private final Clock clock;
    private final TransactionTemplate newTransaction;

    public SequenceTriggers(
            SequenceRepository sequences,
            SequenceRunRepository runs,
            SequenceRunWaitRepository waits,
            SequenceEnrolment enrolment,
            SequenceEngine engine,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.sequences = sequences;
        this.runs = runs;
        this.waits = waits;
        this.enrolment = enrolment;
        this.engine = engine;
        this.clock = clock;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** What one event triggers: the waits it resumes and the sequences it enrols the contact in. */
    public record Work(
            EventRecorded event, List<SequenceRunWait> resumes, List<UUID> sequenceIds) {}

    /** The run variable {@code event}: {@code {name, data}}. */
    public static Map<String, Object> snapshot(EventRecorded event) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("name", event.name());
        snapshot.put("data", event.data());

        return snapshot;
    }

    /** Matches and applies one event in transactions of its own (outside any transaction). */
    public void handle(EventRecorded event) {
        apply(Objects.requireNonNull(newTransaction.execute(status -> match(List.of(event)))));
    }

    /**
     * Finds what the events trigger, in the caller's transaction, in event order. Events without a
     * contact trigger nothing; events nothing reacts to are left out.
     */
    public List<Work> match(List<EventRecorded> events) {
        Map<GroupKey, List<EventRecorded>> groups = new LinkedHashMap<>();
        events.stream()
                .filter(event -> event.contactId() != null)
                .forEach(event ->
                        groups.computeIfAbsent(
                                        new GroupKey(event.workspaceId(), event.name()),
                                        key -> new ArrayList<>())
                                .add(event));
        Instant now = clock.instant();
        Map<EventRecorded, Work> matched = new LinkedHashMap<>();
        groups.forEach((key, group) -> matchGroup(key, group, now, matched));

        return events.stream().filter(matched::containsKey).map(matched::get).toList();
    }

    /** Resumes and enrols, each unit in its own transaction; call after the events committed. */
    public void apply(List<Work> work) {
        for (Work item : work) {
            Map<String, Object> snapshot = snapshot(item.event());
            item.resumes().forEach(wait -> resume(wait, snapshot));
            item.sequenceIds().forEach(sequenceId -> enrol(item.event(), sequenceId, snapshot));
        }
    }

    private record GroupKey(UUID workspaceId, String name) {}

    private void matchGroup(
            GroupKey key,
            List<EventRecorded> group,
            Instant now,
            Map<EventRecorded, Work> matched) {
        List<UUID> triggered =
                sequences.findTriggered(
                        key.workspaceId(), SequenceStatus.ACTIVE, TriggerType.EVENT, key.name());
        Map<UUID, List<SequenceRunWait>> waitsByContact = waitsOf(key, group);

        for (EventRecorded event : group) {
            List<SequenceRunWait> resumes =
                    waitsByContact.getOrDefault(event.contactId(), List.of()).stream()
                            .filter(wait -> wait.matches(event.correlationKey(), now))
                            .toList();

            if (!resumes.isEmpty() || !triggered.isEmpty()) {
                matched.put(event, new Work(event, resumes, triggered));
            }
        }
    }

    private Map<UUID, List<SequenceRunWait>> waitsOf(GroupKey key, List<EventRecorded> group) {
        List<UUID> contactIds = group.stream().map(EventRecorded::contactId).distinct().toList();
        Map<UUID, List<SequenceRunWait>> byContact = new LinkedHashMap<>();

        for (int from = 0; from < contactIds.size(); from += CONTACTS_PER_QUERY) {
            List<UUID> chunk =
                    contactIds.subList(
                            from, Math.min(contactIds.size(), from + CONTACTS_PER_QUERY));
            waits.findByWorkspaceIdAndEventNameAndContactIdIn(key.workspaceId(), key.name(), chunk)
                    .forEach(wait ->
                            byContact
                                    .computeIfAbsent(wait.getContactId(), id -> new ArrayList<>())
                                    .add(wait));
        }

        return byContact;
    }

    /**
     * Resumes one waiting run under its row lock: the run must still wait in that step (a timeout
     * or a cancellation may have won the race), and the engine must still wait in the receive task;
     * otherwise nothing changes.
     */
    private void resume(SequenceRunWait wait, Map<String, Object> snapshot) {
        try {
            newTransaction.executeWithoutResult(status ->
                    runs.findLockedByIdAndWorkspaceId(wait.getRunId(), wait.getWorkspaceId())
                            .filter(run -> run.isWaitingFor(wait.getStepKey(), wait.getEventName()))
                            .ifPresent(run -> {
                                waits.deleteOfRun(run.getWorkspaceId(), run.getId());
                                run.receive(snapshot);

                                if (!engine.receive(
                                        run.getWorkspaceId(), run.getId(), wait.getStepKey())) {
                                    status.setRollbackOnly();
                                }
                            }));
        } catch (RuntimeException exception) {
            log.warn(
                    "Sequence run {} could not receive its event: {}",
                    wait.getRunId(),
                    exception.getClass().getName());
        }
    }

    private void enrol(EventRecorded event, UUID sequenceId, Map<String, Object> snapshot) {
        try {
            enrolment.enrol(
                    event.workspaceId(),
                    sequenceId,
                    event.contactId(),
                    snapshot,
                    event.correlationKey(),
                    Map.of());
        } catch (RuntimeException exception) {
            log.warn(
                    "Enrolment in sequence {} failed: {}",
                    sequenceId,
                    exception.getClass().getName());
        }
    }
}
