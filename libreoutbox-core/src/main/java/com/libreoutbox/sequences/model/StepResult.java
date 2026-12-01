// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

import java.time.Instant;

/** What a step executor decided; the run processor applies it to the run. */
public sealed interface StepResult {
    /** The outcome recorded in the run's step history. */
    StepOutcome outcome();

    /** A short, non-personal description for the step history, or {@code null}. */
    String detail();

    /**
     * Continue with {@code next} immediately; a {@code null} branch ends the run ({@code FAILED}
     * for the {@code FAILED} outcome, {@code COMPLETED} otherwise).
     */
    record Advance(StepOutcome outcome, String next, String detail) implements StepResult {}

    /** Sleep until {@code wakeAt}, then complete the step with {@code resumeWith}. */
    record Sleep(StepOutcome outcome, Instant wakeAt, StepOutcome resumeWith, String detail)
            implements StepResult {}

    /** Wait for {@code event} until {@code timeoutAt}. */
    record Wait(String event, Instant timeoutAt, String detail) implements StepResult {
        @Override
        public StepOutcome outcome() {
            return StepOutcome.WAITING;
        }
    }

    /** Run the step again at {@code wakeAt}. */
    record Retry(Instant wakeAt, String detail) implements StepResult {
        @Override
        public StepOutcome outcome() {
            return StepOutcome.RETRYING;
        }
    }

    /** End the run with {@code status} and {@code reason}. */
    record End(RunStatus status, StepOutcome outcome, String reason, String detail)
            implements StepResult {}
}
