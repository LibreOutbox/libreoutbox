// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.sequences.service.SequenceStepRunner;
import java.util.UUID;
import org.flowable.common.engine.api.delegate.event.FlowableEngineEventType;
import org.flowable.common.engine.api.delegate.event.FlowableEntityEvent;
import org.flowable.engine.RuntimeService;
import org.flowable.job.api.Job;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class DeadLetterListenerTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID RUN = UUID.randomUUID();

    private final SequenceStepRunner runner = mock(SequenceStepRunner.class);
    private final RuntimeService runtime = mock(RuntimeService.class);

    @SuppressWarnings("unchecked")
    private final ObjectProvider<RuntimeService> provider = mock(ObjectProvider.class);

    private final DeadLetterListener listener = new DeadLetterListener(runner, provider);

    private static FlowableEntityEvent event(FlowableEngineEventType type, String tenant) {
        Job job = mock(Job.class);
        when(job.getProcessInstanceId()).thenReturn(RUN.toString());
        when(job.getTenantId()).thenReturn(tenant);
        FlowableEntityEvent event = mock(FlowableEntityEvent.class);
        when(event.getType()).thenReturn(type);
        when(event.getEntity()).thenReturn(job);

        return event;
    }

    @Test
    void given_deadLetteredJobOfRun_when_onEvent_then_runFailsAndInstanceIsDeleted() {
        // GIVEN
        when(provider.getObject()).thenReturn(runtime);

        // WHEN
        listener.onEvent(
                event(FlowableEngineEventType.JOB_MOVED_TO_DEADLETTER, WORKSPACE.toString()));

        // THEN
        verify(runner).fail(WORKSPACE, RUN);
        verify(runtime).deleteProcessInstance(RUN.toString(), DeadLetterListener.DELETE_REASON);
        assertThat(listener.isFailOnException()).isFalse();
        assertThat(listener.getTypes().contains(FlowableEngineEventType.JOB_MOVED_TO_DEADLETTER))
                .isTrue();
    }

    @Test
    void given_otherEventOrJobWithoutTenant_when_onEvent_then_ignored() {
        // WHEN
        listener.onEvent(
                event(FlowableEngineEventType.JOB_EXECUTION_SUCCESS, WORKSPACE.toString()));
        listener.onEvent(event(FlowableEngineEventType.JOB_MOVED_TO_DEADLETTER, ""));

        // THEN
        verify(runner, never()).fail(any(), any());
    }
}
