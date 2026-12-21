// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.sequences.engine.ActivityId.Part;
import com.libreoutbox.sequences.model.StepDecision;
import com.libreoutbox.sequences.model.StepOutcome;
import com.libreoutbox.sequences.service.SequenceStepRunner;
import java.util.Map;
import java.util.UUID;
import org.flowable.engine.delegate.BpmnError;
import org.flowable.engine.delegate.DelegateExecution;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SequenceStepDelegateTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID RUN = UUID.randomUUID();

    private final SequenceStepRunner runner = mock(SequenceStepRunner.class);
    private final SequenceStepDelegate delegate = new SequenceStepDelegate(runner);

    private static DelegateExecution execution(Part part) {
        DelegateExecution execution = mock(DelegateExecution.class);
        when(execution.getCurrentActivityId()).thenReturn(ActivityId.of("pause", part));
        when(execution.getTenantId()).thenReturn(WORKSPACE.toString());
        when(execution.getProcessInstanceId()).thenReturn(RUN.toString());

        return execution;
    }

    @Test
    void given_stepTask_when_execute_then_runnerExecutesAndVariablesAreSet() {
        // GIVEN
        DelegateExecution execution = execution(Part.STEP);
        when(runner.execute(WORKSPACE, RUN, "pause"))
                .thenReturn(StepDecision.proceed(Map.of(ProcessVariables.OUTCOME, "YES")));

        // WHEN
        delegate.execute(execution);

        // THEN
        verify(execution).setVariable(ProcessVariables.OUTCOME, "YES");
    }

    @ParameterizedTest
    @CsvSource({"ELAPSED, ELAPSED", "RECEIVED, RECEIVED", "TIMED_OUT, TIMED_OUT"})
    void given_resumeTask_when_execute_then_runnerResumesWithOutcome(
            Part part, StepOutcome outcome) {
        // GIVEN
        DelegateExecution execution = execution(part);
        when(runner.resume(WORKSPACE, RUN, "pause", outcome))
                .thenReturn(StepDecision.proceed(Map.of()));

        // WHEN
        delegate.execute(execution);

        // THEN
        verify(runner).resume(WORKSPACE, RUN, "pause", outcome);
    }

    @Test
    void given_lapsedWait_when_execute_then_runnerTimesOutWithHistoryCheck() {
        // GIVEN
        DelegateExecution execution = execution(Part.LAPSED);
        when(runner.timeOut(WORKSPACE, RUN, "pause"))
                .thenReturn(StepDecision.proceed(Map.of(ProcessVariables.OUTCOME, "RECEIVED")));

        // WHEN
        delegate.execute(execution);

        // THEN
        verify(execution).setVariable(ProcessVariables.OUTCOME, "RECEIVED");
        verify(runner, never()).resume(any(), any(), any(), any());
    }

    @Test
    void given_endedRun_when_execute_then_runEndedErrorWithoutVariables() {
        // GIVEN
        DelegateExecution execution = execution(Part.STEP);
        when(runner.execute(WORKSPACE, RUN, "pause")).thenReturn(StepDecision.ended());

        // WHEN
        // THEN
        assertThatThrownBy(() -> delegate.execute(execution))
                .isInstanceOfSatisfying(
                        BpmnError.class,
                        error ->
                                org.assertj.core.api.Assertions.assertThat(error.getErrorCode())
                                        .isEqualTo(ProcessVariables.RUN_ENDED));
        verify(execution, never()).setVariable(any(), any());
    }

    @Test
    void given_nonTaskElement_when_execute_then_rejected() {
        // GIVEN
        DelegateExecution execution = execution(Part.TIMER);

        // WHEN
        // THEN
        assertThatThrownBy(() -> delegate.execute(execution))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void given_lifetimeTimer_when_expireDelegate_then_runExpires() {
        // GIVEN
        DelegateExecution execution = execution(Part.STEP);

        // WHEN
        new SequenceExpireDelegate(runner).execute(execution);

        // THEN
        verify(runner).expire(WORKSPACE, RUN);
    }
}
