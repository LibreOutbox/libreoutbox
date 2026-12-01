// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import com.libreoutbox.sequences.model.StepOutcome;
import com.libreoutbox.sequences.model.StepType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/**
 * One entry of a run's step history. The detail is written by LibreOutbox (message ids, error
 * codes, wake-up times) and never contains personal data.
 */
@Getter
@Entity
@Immutable
@Table(name = "sequence_run_steps")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SequenceRunStep extends WorkspaceScopedEntity {
    public static final int MAX_DETAIL = 500;

    @Column(name = "sequence_id", nullable = false, updatable = false)
    private UUID sequenceId;

    @Column(name = "run_id", nullable = false, updatable = false)
    private UUID runId;

    @Column(name = "sequence_number", nullable = false, updatable = false)
    private int sequenceNumber;

    @Column(name = "step_key", nullable = false, updatable = false, length = 64)
    private String stepKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "step_type", nullable = false, updatable = false, length = 20)
    private StepType stepType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private StepOutcome outcome;

    @Column(updatable = false, length = MAX_DETAIL)
    private String detail;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    public SequenceRunStep(
            SequenceRun run,
            int sequenceNumber,
            String stepKey,
            StepType stepType,
            StepOutcome outcome,
            String detail,
            Instant occurredAt) {
        super(run.getWorkspaceId());
        this.sequenceId = run.getSequenceId();
        this.runId = run.getId();
        this.sequenceNumber = sequenceNumber;
        this.stepKey = stepKey;
        this.stepType = stepType;
        this.outcome = outcome;
        this.detail =
                detail == null || detail.length() <= MAX_DETAIL
                        ? detail
                        : detail.substring(0, MAX_DETAIL);
        this.occurredAt = occurredAt;
    }
}
