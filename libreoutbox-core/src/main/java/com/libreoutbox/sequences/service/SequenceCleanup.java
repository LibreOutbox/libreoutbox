// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import com.libreoutbox.sequences.engine.SequenceEngine;
import com.libreoutbox.sequences.model.RunStatus;
import com.libreoutbox.sequences.model.SequenceStatus;
import com.libreoutbox.sequences.repository.SequenceRepository;
import com.libreoutbox.sequences.repository.SequenceRunRepository;
import com.libreoutbox.sequences.repository.SequenceRunWaitRepository;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import java.util.function.IntSupplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Removes engine state that no longer has a purpose: the process instances of an archived sequence,
 * and every instance and deployment of a deleted workspace. The read model is updated set-wise in
 * one statement; the engine is cleaned in batches of {@value #BATCH} instances, each in its own
 * short transaction, so even a sequence with a very large number of open runs never needs one huge
 * transaction. A cleanup interrupted by a crash leaves only instances whose runs already ended; any
 * of them that wakes up ends itself at its next step.
 */
@Slf4j
@Component
public class SequenceCleanup {
    static final int BATCH = 200;
    static final String ARCHIVED_REASON = "sequence-archived";
    static final String WORKSPACE_DELETED = "workspace-deleted";

    private final SequenceRepository sequences;
    private final SequenceRunRepository runs;
    private final SequenceRunWaitRepository waits;
    private final SequenceEngine engine;
    private final Clock clock;
    private final TransactionTemplate newTransaction;

    public SequenceCleanup(
            SequenceRepository sequences,
            SequenceRunRepository runs,
            SequenceRunWaitRepository waits,
            SequenceEngine engine,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.sequences = sequences;
        this.runs = runs;
        this.waits = waits;
        this.engine = engine;
        this.clock = clock;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Deletes the process instances of an archived sequence. */
    public void deleteInstancesOfSequence(UUID workspaceId, UUID sequenceId) {
        inBatches(() ->
                engine.deleteInstancesOfSequence(workspaceId, sequenceId, ARCHIVED_REASON, BATCH));
    }

    /**
     * Archives the sequences of a deleted workspace, cancels its open runs and deletes its process
     * instances and deployments from the engine.
     */
    public void purgeWorkspace(UUID workspaceId) {
        newTransaction.executeWithoutResult(status -> {
            sequences.archiveAllOfWorkspace(workspaceId, SequenceStatus.ARCHIVED);
            runs.endOpenOfWorkspace(
                    workspaceId,
                    RunStatus.OPEN,
                    RunStatus.CANCELLED,
                    WORKSPACE_DELETED,
                    clock.instant());
            waits.deleteOfWorkspace(workspaceId);
        });
        inBatches(() -> engine.deleteInstancesOfWorkspace(workspaceId, WORKSPACE_DELETED, BATCH));
        inBatches(() -> engine.deleteDeploymentsOfWorkspace(workspaceId, BATCH));
    }

    private void inBatches(IntSupplier batch) {
        try {
            while (Objects.requireNonNull(newTransaction.execute(status -> batch.getAsInt())) > 0) {
                // next batch
            }
        } catch (RuntimeException exception) {
            log.warn("Sequence cleanup stopped: {}", exception.getClass().getName());
        }
    }
}
