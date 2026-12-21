// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import com.libreoutbox.events.model.EventRecorded;
import com.libreoutbox.events.service.EventService;
import com.libreoutbox.sequences.engine.SequenceEngine;
import com.libreoutbox.sequences.entity.SequenceRun;
import com.libreoutbox.sequences.entity.SequenceRunWait;
import com.libreoutbox.sequences.model.SequenceStatus;
import com.libreoutbox.sequences.model.TriggerType;
import com.libreoutbox.sequences.repository.SequenceRepository;
import com.libreoutbox.sequences.repository.SequenceRunRepository;
import com.libreoutbox.sequences.repository.SequenceRunWaitRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListener;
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
 * event. After commit, {@link #recheck} repeats the waits query once in a short read-only
 * transaction to catch waits that registered while the events were uncommitted; events nothing
 * reacts to cost only that.
 *
 * <p>A wait may also be satisfied by an event stored before it started (see {@code
 * WaitForEventStep}): it checks the stored events when it registers ({@link #onWaitRegistered}),
 * when a live event resumes it (the oldest stored match wins) and once more at its timeout.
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
    private final EventService events;
    private final Clock clock;
    private final TransactionTemplate newTransaction;
    private final TransactionTemplate newReadTransaction;

    public SequenceTriggers(
            SequenceRepository sequences,
            SequenceRunRepository runs,
            SequenceRunWaitRepository waits,
            SequenceEnrolment enrolment,
            SequenceEngine engine,
            EventService events,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.sequences = sequences;
        this.runs = runs;
        this.waits = waits;
        this.enrolment = enrolment;
        this.engine = engine;
        this.events = events;
        this.clock = clock;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.newReadTransaction = new TransactionTemplate(transactionManager);
        this.newReadTransaction.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.newReadTransaction.setReadOnly(true);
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
        Instant now = clock.instant();
        Map<EventRecorded, Work> matched = new LinkedHashMap<>();
        groups(events).forEach((key, group) -> matchGroup(key, group, now, matched));

        return events.stream().filter(matched::containsKey).map(matched::get).toList();
    }

    /** The events with a contact, by workspace and event name. */
    private static Map<GroupKey, List<EventRecorded>> groups(List<EventRecorded> events) {
        Map<GroupKey, List<EventRecorded>> groups = new LinkedHashMap<>();
        events.stream()
                .filter(event -> event.contactId() != null)
                .forEach(event ->
                        groups.computeIfAbsent(
                                        new GroupKey(event.workspaceId(), event.name()),
                                        key -> new ArrayList<>())
                                .add(event));

        return groups;
    }

    /** Resumes and enrols, each unit in its own transaction; call after the events committed. */
    public void apply(List<Work> work) {
        for (Work item : work) {
            item.resumes().forEach(wait -> resume(wait, Optional.of(item.event())));
            item.sequenceIds().forEach(sequenceId -> enrol(item.event(), sequenceId));
        }
    }

    /**
     * Looks for waits the before-commit match could not see: a wait that committed after the events
     * were matched but before they committed found no stored event when it registered either. Call
     * after the events committed and {@link #apply} ran. Costs one indexed waits query per
     * workspace, event name and {@value #CONTACTS_PER_QUERY} contacts, like {@link #match}; each
     * wait found that {@code applied} did not resume is resumed from the stored events, which
     * consumption makes safe to repeat.
     */
    public void recheck(List<EventRecorded> events, List<Work> applied) {
        Map<GroupKey, List<EventRecorded>> groups = groups(events);

        if (groups.isEmpty()) {
            return;
        }

        Set<UUID> resumed = new HashSet<>();
        applied.forEach(item -> item.resumes().forEach(wait -> resumed.add(wait.getRunId())));
        Instant now = clock.instant();
        Map<UUID, SequenceRunWait> missed = new LinkedHashMap<>();

        newReadTransaction.executeWithoutResult(status ->
                groups.forEach((key, group) -> {
                    Map<UUID, List<SequenceRunWait>> waitsByContact = waitsOf(key, group);

                    for (EventRecorded event : group) {
                        waitsByContact.getOrDefault(event.contactId(), List.of()).stream()
                                .filter(wait -> !resumed.contains(wait.getRunId()))
                                .filter(wait -> wait.matches(event.correlationKey(), now))
                                .forEach(wait -> missed.putIfAbsent(wait.getRunId(), wait));
                    }
                }));
        missed.values().forEach(wait -> resume(wait, Optional.empty()));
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

    /** Check stored events only once the engine's receive task has committed. */
    @TransactionalEventListener
    public void onWaitRegistered(SequenceRunWait wait) {
        resume(wait, Optional.empty());
    }

    /**
     * The oldest unconsumed event the run's current wait may use: stored at or after the segment
     * start ({@code eventsSince}) and before the wait's timeout. Runs without a segment start
     * (started before event history existed) continue matching live events only.
     */
    static Optional<EventRecorded> earlierEvent(EventService events, SequenceRun run) {
        if (run.getEventsSince() == null) {
            return Optional.empty();
        }

        return events.firstForWait(
                run.getWorkspaceId(),
                run.getContactId(),
                run.getWaitingEvent(),
                run.getCorrelationKey(),
                run.getEventsSince(),
                run.getWakeAt(),
                run.excludedEvents());
    }

    /**
     * Resumes one waiting run under its row lock: the run must still wait in that step (a timeout
     * or a cancellation may have won the race), and the engine must still wait in the receive task;
     * otherwise nothing changes. The oldest unconsumed stored event of the wait's segment wins over
     * the incoming one, so events are used in the order they were stored; the incoming event is
     * used when nothing stored matches (also for runs without event history).
     */
    private void resume(SequenceRunWait wait, Optional<EventRecorded> incoming) {
        try {
            newTransaction.executeWithoutResult(status ->
                    runs.findLockedByIdAndWorkspaceId(wait.getRunId(), wait.getWorkspaceId())
                            .filter(run -> run.isWaitingFor(wait.getStepKey(), wait.getEventName()))
                            .ifPresent(run -> {
                                Optional<EventRecorded> match =
                                        earlierEvent(events, run).or(() -> incoming);
                                if (match.isEmpty() || !run.consume(match.get().eventUuid())) {
                                    return;
                                }

                                waits.deleteOfRun(run.getWorkspaceId(), run.getId());
                                run.receive(snapshot(match.get()));
                                run.waitResolved(clock.instant());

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

    private void enrol(EventRecorded event, UUID sequenceId) {
        try {
            enrolment.enrol(event.workspaceId(), sequenceId, event.contactId(), event, Map.of());
        } catch (RuntimeException exception) {
            log.warn(
                    "Enrolment in sequence {} failed: {}",
                    sequenceId,
                    exception.getClass().getName());
        }
    }
}
