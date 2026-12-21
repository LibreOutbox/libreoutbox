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
 *
 * <p>Besides events arriving while it waits, a wait uses the oldest matching event that the run has
 * not used yet and that was stored since the step before the wait began (and before the timeout):
 * since the start of the previous step that is not a wait, since the previous wait resolved, or,
 * for a wait right after the trigger, since the trigger event was stored (the run's start for
 * manual and scheduled runs). So a wait reached after sending an email only sees events stored
 * since that send step started, and the trigger event and events consumed by earlier waits never
 * count again. Stored events are checked when the wait starts and once more right before the
 * timeout branch is taken.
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
