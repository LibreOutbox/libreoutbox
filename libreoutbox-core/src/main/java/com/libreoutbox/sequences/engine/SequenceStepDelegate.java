// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import com.libreoutbox.sequences.model.StepDecision;
import com.libreoutbox.sequences.model.StepOutcome;
import com.libreoutbox.sequences.service.SequenceStepRunner;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.flowable.engine.delegate.BpmnError;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.springframework.stereotype.Component;

/**
 * The service task of every step ({@code ${sequenceStep}}): executes the step, or completes a
 * paused step after its timer fired or its event arrived, depending on which of the step's elements
 * is running. The workspace is the process instance's tenant and the run is the process instance.
 * When the run ended, the {@link ProcessVariables#RUN_ENDED} error ends the process instance; it is
 * thrown here, outside of any transactional proxy, so it never marks the engine's transaction for
 * rollback.
 */
@Component(SequenceCompiler.STEP_DELEGATE)
@RequiredArgsConstructor
public class SequenceStepDelegate implements JavaDelegate {
    private final SequenceStepRunner runner;

    @Override
    public void execute(DelegateExecution execution) {
        ActivityId activity = ActivityId.parse(execution.getCurrentActivityId());
        UUID workspaceId = UUID.fromString(execution.getTenantId());
        UUID runId = UUID.fromString(execution.getProcessInstanceId());
        String step = activity.stepKey();
        StepDecision decision =
                switch (activity.part()) {
                    case STEP -> runner.execute(workspaceId, runId, step);
                    case ELAPSED -> runner.resume(workspaceId, runId, step, StepOutcome.ELAPSED);
                    case RECEIVED -> runner.resume(workspaceId, runId, step, StepOutcome.RECEIVED);
                    case TIMED_OUT ->
                            runner.resume(workspaceId, runId, step, StepOutcome.TIMED_OUT);
                    case LAPSED -> runner.timeOut(workspaceId, runId, step);
                    default ->
                            throw new IllegalStateException(
                                    "Not a step task: " + execution.getCurrentActivityId());
                };

        apply(execution, decision);
    }

    /** Sets the decision's variables, or ends the process instance when the run ended. */
    static void apply(DelegateExecution execution, StepDecision decision) {
        if (decision.runEnded()) {
            throw new BpmnError(ProcessVariables.RUN_ENDED);
        }

        decision.variables().forEach(execution::setVariable);
    }
}
