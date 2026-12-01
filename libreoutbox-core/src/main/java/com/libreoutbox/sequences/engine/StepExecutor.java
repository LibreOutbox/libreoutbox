// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import com.libreoutbox.sequences.model.StepContext;
import com.libreoutbox.sequences.model.StepOutcome;
import com.libreoutbox.sequences.model.StepResult;
import com.libreoutbox.sequences.model.StepType;

/** Executes the steps of one type (a strategy per {@link StepType}). */
public interface StepExecutor {
    StepType type();

    /**
     * Whether the step is executed outside the engine's transactions by a dedicated worker (an
     * external worker task) instead of by the step delegate.
     */
    default boolean external() {
        return false;
    }

    /** Executes the step for the first time (or again after a retry). */
    StepResult execute(StepContext context);

    /**
     * Completes a step that paused the run (a delay or a wait) with the outcome it was woken with.
     */
    default StepResult resume(StepContext context, StepOutcome outcome) {
        throw new IllegalStateException(type() + " steps cannot be resumed with " + outcome);
    }
}
