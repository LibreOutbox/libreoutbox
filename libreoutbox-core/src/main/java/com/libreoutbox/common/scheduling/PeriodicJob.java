// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.scheduling;

import java.time.Duration;

/**
 * A job that runs at a fixed interval on exactly one node of the cluster. Declare an implementation
 * as a Spring bean; nodes with the {@code scheduler} role register it with the clustered Quartz
 * scheduler on start-up (interval changes are applied on the next start), and Quartz never runs two
 * executions of the same job at once. Missed runs (all scheduler nodes down) are not caught up: the
 * next run happens one interval after a scheduler is back.
 *
 * <p>Jobs must be idempotent and bounded: they process their work in batches and leave the rest to
 * the next run. An exception is logged and the job runs again at the next interval.
 */
public interface PeriodicJob {
    /** Stable, unique key of the job, for example {@code identity.session-cleanup}. */
    String name();

    /** Time between the end of one run's trigger and the next. */
    Duration interval();

    /** Does one run of the job. */
    void run();
}
