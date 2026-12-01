// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/**
 * A run waiting in a {@code WAIT_FOR_EVENT} step. Incoming events find the runs to resume through
 * this small indexed table ({@code workspace_id, contact_id, event_name}) and only then signal the
 * engine, so the engine is never queried per event. The row exists while the run waits.
 */
@Getter
@Entity
@Immutable
@Table(name = "sequence_run_waits")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SequenceRunWait extends WorkspaceScopedEntity {
    @Column(name = "sequence_id", nullable = false, updatable = false)
    private UUID sequenceId;

    @Column(name = "run_id", nullable = false, updatable = false)
    private UUID runId;

    @Column(name = "contact_id", nullable = false, updatable = false)
    private UUID contactId;

    @Column(name = "event_name", nullable = false, updatable = false, length = 100)
    private String eventName;

    @Column(name = "correlation_key", updatable = false, length = 200)
    private String correlationKey;

    @Column(name = "step_key", nullable = false, updatable = false, length = 64)
    private String stepKey;

    @Column(name = "timeout_at", nullable = false, updatable = false)
    private Instant timeoutAt;

    public SequenceRunWait(SequenceRun run, String eventName, Instant timeoutAt) {
        super(run.getWorkspaceId());
        this.sequenceId = run.getSequenceId();
        this.runId = run.getId();
        this.contactId = run.getContactId();
        this.eventName = eventName;
        this.correlationKey = run.getCorrelationKey();
        this.stepKey = run.getCurrentStep();
        this.timeoutAt = timeoutAt;
    }

    /**
     * Whether the event resumes this wait: the run's correlation key must match when it has one,
     * and the timeout must not have passed (a timed-out wait is left to the engine's timer).
     */
    public boolean matches(String eventCorrelationKey, Instant now) {
        boolean correlated = correlationKey == null || correlationKey.equals(eventCorrelationKey);

        return correlated && now.isBefore(timeoutAt);
    }
}
