// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import com.libreoutbox.sequences.service.SequenceStepRunner;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.flowable.common.engine.api.delegate.event.FlowableEntityEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEvent;
import org.flowable.common.engine.api.delegate.event.FlowableEventListener;
import org.flowable.common.engine.api.delegate.event.FlowableEventType;
import org.flowable.engine.RuntimeService;
import org.flowable.job.api.Job;
import org.springframework.beans.factory.ObjectProvider;

/**
 * When the engine gives up on a job of a run (its retries are exhausted after unexpected errors),
 * fails the run in the read model and deletes its process instance, so nothing is left stuck in the
 * engine. Runs in the engine's transaction that moves the job to the dead-letter table.
 */
@Slf4j
class DeadLetterListener implements FlowableEventListener {
    static final String DELETE_REASON = "failed";

    private final SequenceStepRunner runner;
    private final ObjectProvider<RuntimeService> runtime;

    DeadLetterListener(SequenceStepRunner runner, ObjectProvider<RuntimeService> runtime) {
        this.runner = runner;
        this.runtime = runtime;
    }

    @Override
    public void onEvent(FlowableEvent event) {
        if (event.getType() != FlowableEngineEventType.JOB_MOVED_TO_DEADLETTER
                || !(event instanceof FlowableEntityEvent entityEvent)
                || !(entityEvent.getEntity() instanceof Job job)
                || job.getProcessInstanceId() == null
                || job.getTenantId() == null
                || job.getTenantId().isEmpty()) {
            return;
        }

        log.warn(
                "Sequence run {} failed: a job of element {} exhausted its retries",
                job.getProcessInstanceId(),
                job.getElementId());
        runner.fail(
                UUID.fromString(job.getTenantId()), UUID.fromString(job.getProcessInstanceId()));
        runtime.getObject().deleteProcessInstance(job.getProcessInstanceId(), DELETE_REASON);
    }

    @Override
    public Set<? extends FlowableEventType> getTypes() {
        return Set.of(FlowableEngineEventType.JOB_MOVED_TO_DEADLETTER);
    }

    @Override
    public boolean isFailOnException() {
        return false;
    }

    @Override
    public boolean isFireOnTransactionLifecycleEvent() {
        return false;
    }

    @Override
    public String getOnTransaction() {
        return null;
    }
}
