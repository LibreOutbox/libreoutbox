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

/** {@code DELAY}: sleeps for the duration, then continues with {@code next}. */
@Component
public class DelayStep implements StepExecutor {
    @Override
    public StepType type() {
        return StepType.DELAY;
    }

    @Override
    public StepResult execute(StepContext context) {
        Instant wakeAt = context.now().plus(Duration.parse(context.step().duration()));

        return new StepResult.Sleep(
                StepOutcome.DELAYED, wakeAt, StepOutcome.ELAPSED, "until " + wakeAt);
    }

    @Override
    public StepResult resume(StepContext context, StepOutcome outcome) {
        if (outcome != StepOutcome.ELAPSED) {
            return StepExecutor.super.resume(context, outcome);
        }

        return new StepResult.Advance(StepOutcome.ELAPSED, context.step().next(), null);
    }
}
