// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import com.libreoutbox.sequences.model.StepContext;
import com.libreoutbox.sequences.model.StepOutcome;
import com.libreoutbox.sequences.model.StepResult;
import com.libreoutbox.sequences.model.StepType;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * {@code WAIT_FOR_EVENT}: waits until the contact records the event (matching the run's correlation
 * key when it has one), then continues with {@code received}; after the timeout with {@code
 * timedOut}.
 */
@Component
public class WaitForEventStep implements StepExecutor {
    @Override
    public StepType type() {
        return StepType.WAIT_FOR_EVENT;
    }

    @Override
    public StepResult execute(StepContext context) {
        Instant timeoutAt = context.now().plus(Duration.parse(context.step().timeout()));

        return new StepResult.Wait(context.step().event(), timeoutAt, "until " + timeoutAt);
    }

    @Override
    public StepResult resume(StepContext context, StepOutcome outcome) {
        return switch (outcome) {
            case RECEIVED ->
                    new StepResult.Advance(StepOutcome.RECEIVED, context.step().received(), null);
            case TIMED_OUT ->
                    new StepResult.Advance(StepOutcome.TIMED_OUT, context.step().timedOut(), null);
            default -> StepExecutor.super.resume(context, outcome);
        };
    }
}
