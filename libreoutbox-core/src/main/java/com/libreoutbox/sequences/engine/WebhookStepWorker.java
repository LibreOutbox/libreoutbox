// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.sequences.model.StepContext;
import com.libreoutbox.sequences.model.StepDecision;
import com.libreoutbox.sequences.model.StepResult;
import com.libreoutbox.sequences.model.StepType;
import com.libreoutbox.sequences.service.SequenceStepRunner;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.ManagementService;
import org.flowable.engine.runtime.ExternalWorkerCompletionBuilder;
import org.flowable.job.api.AcquiredExternalWorkerJob;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Executes {@code WEBHOOK} steps, which the engine hands out as external worker jobs, so the HTTP
 * call never runs inside a database transaction: a short transaction locks a batch of calls and
 * another prepares each one, the call runs without a transaction, and a last short transaction
 * records the outcome and completes the job (the process then continues in a new engine job). A
 * node that crashes mid-call loses its lock after {@code libreoutbox.sequences.webhooks.lock-time}
 * and another worker repeats the call with the same delivery id. Runs on {@code worker} nodes; jobs
 * of every workspace are served, each with its own workspace (the job's tenant).
 */
@Slf4j
@Component
@ConditionalOnNodeRole(NodeRole.WORKER)
public class WebhookStepWorker {
    /** Retry delay after an unexpected error before the engine's retries run out. */
    static final Duration ERROR_RETRY = Duration.ofMinutes(1);

    private final ManagementService management;
    private final SequenceStepRunner runner;
    private final StepExecutors executors;
    private final TransactionTemplate transaction;
    private final LibreOutboxProperties.Webhooks settings;
    private final boolean enabled;
    private final String workerId = "libreoutbox-" + UUID.randomUUID();

    public WebhookStepWorker(
            ManagementService management,
            SequenceStepRunner runner,
            StepExecutors executors,
            PlatformTransactionManager transactionManager,
            LibreOutboxProperties properties) {
        this.management = management;
        this.runner = runner;
        this.executors = executors;
        this.transaction = new TransactionTemplate(transactionManager);
        this.settings = properties.sequences().webhooks();
        this.enabled = properties.sequences().enabled();
    }

    @Scheduled(
            fixedDelayString = "${libreoutbox.sequences.webhooks.poll-interval:PT1S}",
            initialDelayString = "${libreoutbox.sequences.webhooks.poll-interval:PT1S}")
    public void poll() {
        if (!enabled) {
            return;
        }

        try {
            processOnce();
        } catch (RuntimeException exception) {
            log.warn("Webhook step poll failed: {}", exception.getClass().getName());
        }
    }

    /**
     * Locks and executes one batch of pending webhook calls.
     *
     * @return the number of calls handled (0 when none were pending)
     */
    public int processOnce() {
        List<AcquiredExternalWorkerJob> jobs =
                management
                        .createExternalWorkerJobAcquireBuilder()
                        .topic(SequenceCompiler.WEBHOOK_TOPIC, settings.lockTime())
                        .onlyBpmn()
                        .acquireAndLock(settings.batchSize(), workerId);

        for (AcquiredExternalWorkerJob job : jobs) {
            handle(job);
        }

        return jobs.size();
    }

    private void handle(AcquiredExternalWorkerJob job) {
        try {
            call(job);
        } catch (RuntimeException exception) {
            log.warn(
                    "Webhook step of run {} failed: {}",
                    job.getProcessInstanceId(),
                    exception.getClass().getName());
            fail(job);
        }
    }

    private void call(AcquiredExternalWorkerJob job) {
        UUID workspaceId = UUID.fromString(job.getTenantId());
        UUID runId = UUID.fromString(job.getProcessInstanceId());
        String step = ActivityId.parse(job.getElementId()).stepKey();
        int attempt = attempt(job);
        Optional<StepContext> context =
                transaction.execute(status -> {
                    Optional<StepContext> prepared =
                            runner.prepareExternal(workspaceId, runId, step, attempt);

                    if (prepared.isEmpty()) {
                        complete(job, StepDecision.ended());
                    }

                    return prepared;
                });

        if (context == null || context.isEmpty()) {
            return;
        }

        StepResult result = executors.of(StepType.WEBHOOK).execute(context.get());
        transaction.executeWithoutResult(
                status -> complete(job, runner.completeExternal(context.get(), result)));
    }

    private void complete(AcquiredExternalWorkerJob job, StepDecision decision) {
        ExternalWorkerCompletionBuilder completion =
                management.createExternalWorkerCompletionBuilder(job.getId(), workerId);

        if (decision.runEnded()) {
            completion.bpmnError(ProcessVariables.RUN_ENDED);
        } else {
            completion.variables(decision.variables()).complete();
        }
    }

    /** Releases the job for a later retry; the engine fails the run once its retries run out. */
    private void fail(AcquiredExternalWorkerJob job) {
        try {
            management
                    .createExternalWorkerJobFailureBuilder(job.getId(), workerId)
                    .errorMessage("Webhook step failed unexpectedly")
                    .retryTimeout(ERROR_RETRY)
                    .fail();
        } catch (RuntimeException exception) {
            // The lock expires and the call is picked up again.
            log.warn(
                    "Webhook step of run {} could not record its failure: {}",
                    job.getProcessInstanceId(),
                    exception.getClass().getName());
        }
    }

    private static int attempt(AcquiredExternalWorkerJob job) {
        return job.getVariables().get(ProcessVariables.ATTEMPT) instanceof Integer attempt
                ? attempt
                : 0;
    }
}
