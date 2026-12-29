// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import com.libreoutbox.common.predicate.Predicates;
import com.libreoutbox.common.validation.IsoDurationValidator.Durations;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.events.model.EventRecorded;
import com.libreoutbox.sequences.engine.SequenceEngine;
import com.libreoutbox.sequences.entity.Sequence;
import com.libreoutbox.sequences.entity.SequenceRun;
import com.libreoutbox.sequences.entity.SequenceVersion;
import com.libreoutbox.sequences.model.Reentry;
import com.libreoutbox.sequences.model.RunStatus;
import com.libreoutbox.sequences.model.SequenceDefinition;
import com.libreoutbox.sequences.model.SequenceStatus;
import com.libreoutbox.sequences.policy.ReentryPolicy;
import com.libreoutbox.sequences.repository.SequenceRepository;
import com.libreoutbox.sequences.repository.SequenceRunRepository;
import com.libreoutbox.sequences.repository.SequenceVersionRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Starts runs. The sequence row is share-locked (so its status and published version cannot change
 * meanwhile) and, unless reentry is {@code CONCURRENT}, the contact's row is locked while the
 * reentry policy is checked and the run is inserted, so concurrent triggers for the same contact
 * cannot enrol it twice. Locking the contact instead of the whole sequence lets enrolments of
 * different contacts run in parallel: an exclusive sequence lock serialized every enrolment into a
 * sequence (25 ms lock waits per enrolment in the load test). The run's process instance is started
 * on the published version's process definition in the same transaction; its first step then runs
 * on a worker node.
 */
@Component
@RequiredArgsConstructor
public class SequenceEnrolment {
    private final SequenceRepository sequences;
    private final SequenceVersionRepository versions;
    private final SequenceRunRepository runs;
    private final SequenceEngine engine;
    private final ContactService contacts;
    private final Clock clock;

    /**
     * Enrols the contact in its own transaction (also when called after another transaction
     * committed), if the sequence is active, the event matches the trigger's condition and the
     * reentry policy permits it. The condition is checked before the contact is locked, so events
     * it filters out cost one contact lookup and never use up the contact's {@code ONCE} run.
     *
     * @return the new run, or empty when the contact was not enrolled
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<SequenceRun> enrol(
            UUID workspaceId,
            UUID sequenceId,
            UUID contactId,
            EventRecorded trigger,
            Map<String, Object> runData) {
        Optional<Sequence> sequence =
                sequences
                        .findSharedByIdAndWorkspaceId(sequenceId, workspaceId)
                        .filter(candidate -> candidate.getStatus() == SequenceStatus.ACTIVE);

        if (sequence.isEmpty() || sequence.get().getPublishedVersionId() == null) {
            return Optional.empty();
        }

        SequenceVersion version = publishedVersion(sequence.get());

        if (trigger != null && !matchesCondition(version, contactId, trigger)) {
            return Optional.empty();
        }

        return enrolLocked(version, contactId, trigger, runData);
    }

    /**
     * Enrols the contact in the caller's transaction; the caller must hold a lock (shared or
     * exclusive) of the version's sequence.
     */
    public Optional<SequenceRun> enrolLocked(
            SequenceVersion version,
            UUID contactId,
            EventRecorded trigger,
            Map<String, Object> runData) {
        SequenceDefinition definition = version.getDefinition();
        UUID workspaceId = version.getWorkspaceId();
        UUID sequenceId = version.getSequenceId();

        if (definition.reentry() != Reentry.CONCURRENT && !contacts.lock(workspaceId, contactId)) {
            return Optional.empty();
        }

        boolean permitted =
                ReentryPolicy.permits(
                        definition.reentry(),
                        () ->
                                runs.existsByWorkspaceIdAndSequenceIdAndContactId(
                                        workspaceId, sequenceId, contactId),
                        () ->
                                runs.existsByWorkspaceIdAndSequenceIdAndContactIdAndStatusIn(
                                        workspaceId, sequenceId, contactId, RunStatus.OPEN));

        if (!permitted) {
            return Optional.empty();
        }

        Instant now = clock.instant();
        SequenceRun run =
                new SequenceRun(
                        version,
                        contactId,
                        definition.start(),
                        trigger == null ? Map.of() : SequenceTriggers.snapshot(trigger),
                        trigger == null ? null : trigger.correlationKey(),
                        runData,
                        now,
                        expiry(definition, now));

        if (trigger != null) {
            run.triggeredBy(trigger.eventUuid(), trigger.storedAt());
        }

        SequenceRun saved = runs.save(run);
        engine.start(saved.getId(), version.getProcessDefinitionId(), saved.getExpiresAt());

        return Optional.of(saved);
    }

    /** Whether the event may start a run; an erased contact matches no condition. */
    private boolean matchesCondition(
            SequenceVersion version, UUID contactId, EventRecorded trigger) {
        Map<String, Object> condition = version.getDefinition().trigger().condition();

        if (condition == null) {
            return true;
        }

        return contacts.find(version.getWorkspaceId(), contactId)
                .map(contact ->
                        Predicates.matches(
                                condition,
                                Map.of(
                                        "contact",
                                        contacts.variables(contact),
                                        "event",
                                        SequenceTriggers.snapshot(trigger))))
                .orElse(false);
    }

    /** The published version of a sequence. */
    public SequenceVersion publishedVersion(Sequence sequence) {
        return versions.findByIdAndWorkspaceId(
                        sequence.getPublishedVersionId(), sequence.getWorkspaceId())
                .orElseThrow(() ->
                        new IllegalStateException(
                                "Published version missing: " + sequence.getId()));
    }

    private static Instant expiry(SequenceDefinition definition, Instant now) {
        Duration lifetime = Durations.parsePositive(definition.maxLifetime());

        return lifetime == null ? null : now.plus(lifetime);
    }
}
