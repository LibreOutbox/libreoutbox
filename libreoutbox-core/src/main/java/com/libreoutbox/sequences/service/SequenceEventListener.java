// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import com.libreoutbox.contacts.model.ContactDeletedEvent;
import com.libreoutbox.events.model.EventRecorded;
import com.libreoutbox.sequences.engine.SequenceEngine;
import com.libreoutbox.sequences.entity.SequenceRun;
import com.libreoutbox.sequences.model.RunStatus;
import com.libreoutbox.sequences.model.SequenceArchivedEvent;
import com.libreoutbox.sequences.repository.SequenceRunRepository;
import com.libreoutbox.sequences.repository.SequenceRunWaitRepository;
import com.libreoutbox.spi.events.WorkspaceDeletedEvent;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Connects sequences to the rest of the system: recorded events trigger and resume runs once their
 * transaction committed (a rolled-back event never starts a run); erasing a contact cancels and
 * anonymizes its runs in the erasing transaction; archiving a sequence and deleting a workspace
 * remove the engine's process instances (and, for a workspace, its deployments) after commit.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SequenceEventListener {
    private final SequenceTriggers triggers;
    private final SequenceCleanup cleanup;
    private final SequenceRunRepository runs;
    private final SequenceRunWaitRepository waits;
    private final SequenceEngine engine;
    private final Clock clock;

    /**
     * Collects the events of the recording transaction. Right before it commits, what they trigger
     * is matched in one batch in that transaction (no second connection); after commit the matched
     * runs are resumed and enrolled. Events recorded outside a transaction are ignored, as with an
     * after-commit listener.
     */
    @EventListener
    public void onEventRecorded(EventRecorded event) {
        if (event.contactId() == null
                || !TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }

        pending().add(event);
    }

    /**
     * The events of the current synchronization scope. Looked up among the scope's synchronizations
     * rather than bound as a resource, because a {@code REQUIRES_NEW} transaction suspends
     * synchronizations but not custom resources: its events must commit with it.
     */
    private List<EventRecorded> pending() {
        for (TransactionSynchronization synchronization :
                TransactionSynchronizationManager.getSynchronizations()) {
            if (synchronization instanceof Batch batch) {
                return batch.events;
            }
        }

        Batch batch = new Batch();
        TransactionSynchronizationManager.registerSynchronization(batch);

        return batch.events;
    }

    /** Matches the transaction's events before commit and applies the matches after commit. */
    private final class Batch implements TransactionSynchronization {
        private final List<EventRecorded> events = new ArrayList<>();
        private List<SequenceTriggers.Work> work = List.of();

        @Override
        public void beforeCommit(boolean readOnly) {
            try {
                work = triggers.match(List.copyOf(events));
            } catch (RuntimeException exception) {
                // Sequences that cannot react do not stop the events from being recorded. Matching
                // runs in the recording transaction (no second connection per request), so a
                // database error during matching still fails it, like any other query in it.
                log.warn(
                        "Sequences could not match {} events: {}",
                        events.size(),
                        exception.getClass().getName());
            }
        }

        /**
         * Applies the matches, then looks once more for waits that registered while the events were
         * uncommitted (they could neither be matched nor see the events).
         */
        @Override
        public void afterCommit() {
            try {
                triggers.apply(work);
                triggers.recheck(List.copyOf(events), work);
            } catch (RuntimeException exception) {
                log.warn("Sequences could not process events: {}", exception.getClass().getName());
            }
        }
    }

    @EventListener
    public void onContactDeleted(ContactDeletedEvent event) {
        Instant now = clock.instant();

        for (SequenceRun run :
                runs.findByWorkspaceIdAndContactId(event.workspaceId(), event.contactId())) {
            if (run.getStatus().isOpen()) {
                run.end(RunStatus.CANCELLED, SequenceStepRunner.CONTACT_DELETED, now);
                engine.delete(
                        run.getWorkspaceId(), run.getId(), SequenceStepRunner.CONTACT_DELETED);
            }

            run.eraseContact();
        }

        waits.deleteOfContact(event.workspaceId(), event.contactId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSequenceArchived(SequenceArchivedEvent event) {
        cleanup.deleteInstancesOfSequence(event.workspaceId(), event.sequenceId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onWorkspaceDeleted(WorkspaceDeletedEvent event) {
        cleanup.purgeWorkspace(event.workspaceId());
    }
}
