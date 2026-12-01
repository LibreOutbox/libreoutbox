// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import com.libreoutbox.common.json.JsonMapConverter;
import com.libreoutbox.sequences.model.RunStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * One contact's way through one sequence version: LibreOutbox's read model of a Flowable process
 * instance (whose id is the run id), written by the step delegates in the engine's transactions.
 *
 * <ul>
 *   <li>{@code ACTIVE}: executing {@code currentStep}, or sleeping until {@code wakeAt} (a delay or
 *       a webhook retry).
 *   <li>{@code WAITING}: waits for {@code waitingEvent} (matching {@code correlationKey} when set)
 *       until {@code wakeAt}, the timeout.
 *   <li>{@code stepCount} counts entered steps; it bounds runaway runs and makes idempotency keys
 *       of side effects unique per step execution (a retried engine job sees the same count,
 *       because the failed attempt's update was rolled back with it).
 * </ul>
 */
@Getter
@Entity
@Table(name = "sequence_runs")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SequenceRun extends WorkspaceScopedEntity {
    public static final int MAX_EXIT_REASON = 200;

    @Column(name = "sequence_id", nullable = false, updatable = false)
    private UUID sequenceId;

    @Column(name = "version_id", nullable = false, updatable = false)
    private UUID versionId;

    @Column(name = "contact_id")
    private UUID contactId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RunStatus status;

    @Column(name = "current_step", length = 64)
    private String currentStep;

    @Column(name = "wake_at")
    private Instant wakeAt;

    @Column(name = "waiting_event", length = 100)
    private String waitingEvent;

    @Column(name = "correlation_key", length = 200)
    private String correlationKey;

    @Convert(converter = JsonMapConverter.class)
    @Column(name = "event_snapshot", nullable = false, length = 70_000)
    private Map<String, Object> eventSnapshot = new LinkedHashMap<>();

    @Convert(converter = JsonMapConverter.class)
    @Column(name = "run_data", nullable = false, length = 70_000)
    private Map<String, Object> runData = new LinkedHashMap<>();

    @Column(name = "step_count", nullable = false)
    private int stepCount;

    @Column(name = "history_count", nullable = false)
    private int historyCount;

    @Column(name = "exit_reason", length = MAX_EXIT_REASON)
    private String exitReason;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "expires_at", updatable = false)
    private Instant expiresAt;

    public SequenceRun(
            SequenceVersion version,
            UUID contactId,
            String start,
            Map<String, Object> event,
            String correlationKey,
            Map<String, Object> runData,
            Instant now,
            Instant expiresAt) {
        super(version.getWorkspaceId());
        this.sequenceId = version.getSequenceId();
        this.versionId = version.getId();
        this.contactId = contactId;
        this.status = RunStatus.ACTIVE;
        this.currentStep = start;
        this.correlationKey = correlationKey;
        this.eventSnapshot = new LinkedHashMap<>(event);
        this.runData = new LinkedHashMap<>(runData);
        this.startedAt = now;
        this.expiresAt = expiresAt;
    }

    /** The sequence number of the next history entry. */
    public int nextSequence() {
        historyCount++;

        return historyCount;
    }

    /** Enters a step: counts it and makes it the current one. */
    public void enterStep(String step) {
        this.stepCount++;
        this.currentStep = step;
        resume();
    }

    /** Sleeps in the current step until {@code wakeAt}. */
    public void sleepUntil(Instant wakeAt) {
        this.status = RunStatus.ACTIVE;
        this.wakeAt = wakeAt;
    }

    /** Waits for an event until {@code timeoutAt}. */
    public void waitForEvent(String event, Instant timeoutAt) {
        this.status = RunStatus.WAITING;
        this.waitingEvent = event;
        this.wakeAt = timeoutAt;
    }

    /** Whether the run waits in the step for the event. */
    public boolean isWaitingFor(String step, String event) {
        return status == RunStatus.WAITING
                && step.equals(currentStep)
                && event.equals(waitingEvent);
    }

    /** The awaited event arrived: continue with it as the run's event. */
    public void receive(Map<String, Object> event) {
        this.eventSnapshot = new LinkedHashMap<>(event);
        resume();
    }

    /** A delay, a wait or a retry is over: the current step continues. */
    public void resume() {
        this.status = RunStatus.ACTIVE;
        this.waitingEvent = null;
        this.wakeAt = null;
    }

    /** Removes the personal data of an erased contact. */
    public void eraseContact() {
        this.contactId = null;
        this.correlationKey = null;
        this.eventSnapshot = new LinkedHashMap<>();
        this.runData = new LinkedHashMap<>();
    }

    /** Ends the run with a final status. */
    public void end(RunStatus finalStatus, String reason, Instant now) {
        this.status = finalStatus;
        this.exitReason =
                reason == null || reason.length() <= MAX_EXIT_REASON
                        ? reason
                        : reason.substring(0, MAX_EXIT_REASON);
        this.endedAt = now;
        this.wakeAt = null;
        this.waitingEvent = null;
    }
}
