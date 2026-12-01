// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

/**
 * Names of the process variables and errors shared by the compiler, the delegates and the webhook
 * worker. Variables are deliberately tiny (an outcome name, a date, a counter): the run's data,
 * event and history live in LibreOutbox's own tables, and the process instance id is the run id.
 * Every BPMN expression is one of the fixed expressions written by the compiler over these names;
 * no user input is ever evaluated as an expression.
 */
public final class ProcessVariables {
    /** The outcome of the last step (a {@code StepOutcome} name, or {@code RETRY}). */
    public static final String OUTCOME = "outcome";

    /** DELAY: when the timer fires. */
    public static final String WAKE_AT = "wakeAt";

    /** WAIT_FOR_EVENT: when the wait times out. */
    public static final String TIMEOUT_AT = "timeoutAt";

    /** The run's {@code maxLifetime} deadline (only set when the sequence has one). */
    public static final String EXPIRES_AT = "expiresAt";

    /** WEBHOOK: the attempt number of the next call (0 for the first). */
    public static final String ATTEMPT = "attempt";

    /** WEBHOOK: when the next attempt runs. */
    public static final String RETRY_AT = "retryAt";

    /** The {@link #OUTCOME} of a webhook attempt that is retried later. */
    public static final String RETRY = "RETRY";

    /**
     * The BPMN error a delegate throws after it ended the run in the read model; the error boundary
     * event of the journey sub-process catches it and ends the process instance.
     */
    public static final String RUN_ENDED = "libreoutbox-run-ended";

    private ProcessVariables() {}
}
