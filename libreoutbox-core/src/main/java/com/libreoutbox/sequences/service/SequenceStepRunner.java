// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.events.model.EventRecorded;
import com.libreoutbox.events.service.EventService;
import com.libreoutbox.sequences.engine.ProcessVariables;
import com.libreoutbox.sequences.engine.StepExecutor;
import com.libreoutbox.sequences.engine.StepExecutors;
import com.libreoutbox.sequences.entity.Sequence;
import com.libreoutbox.sequences.entity.SequenceRun;
import com.libreoutbox.sequences.entity.SequenceRunStep;
import com.libreoutbox.sequences.entity.SequenceRunWait;
import com.libreoutbox.sequences.model.RunStatus;
import com.libreoutbox.sequences.model.StepContext;
import com.libreoutbox.sequences.model.StepDecision;
import com.libreoutbox.sequences.model.StepDefinition;
import com.libreoutbox.sequences.model.StepOutcome;
import com.libreoutbox.sequences.model.StepResult;
import com.libreoutbox.sequences.model.StepType;
import com.libreoutbox.sequences.repository.SequenceRepository;
import com.libreoutbox.sequences.repository.SequenceRunRepository;
import com.libreoutbox.sequences.repository.SequenceRunStepRepository;
import com.libreoutbox.sequences.repository.SequenceRunWaitRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Executes the steps of runs for the engine and keeps the run's read model (status, current step,
 * history, waits) in step. Called by the step delegates inside the engine's job transaction and by
 * the webhook worker inside its own short transactions; it never starts a transaction itself, so an
 * unexpected exception rolls the whole job back and the engine retries it.
 *
 * <p>Every method locks the run row first. Cancelling, expiring, receiving an event and executing a
 * step therefore serialize on the run, always in the same lock order (run, then its waits). A run
 * that is no longer open ends its process instance at its next step.
 */
@Component
public class SequenceStepRunner {
    public static final String CONTACT_DELETED = "contact-deleted";
    static final String STEP_LIMIT = "step-limit";
    static final String STEP_FAILED = "step-failed";
    static final String EXPIRED = "max-lifetime";
    static final String ERROR = "error";

    private final SequenceRunRepository runs;
    private final SequenceRunStepRepository history;
    private final SequenceRunWaitRepository waits;
    private final SequenceRepository sequences;
    private final SequenceDefinitionCache definitions;
    private final ContactService contacts;
    private final StepExecutors executors;
    private final EventService events;
    private final ApplicationEventPublisher publisher;
    private final Clock clock;
    private final int maxSteps;

    public SequenceStepRunner(
            SequenceRunRepository runs,
            SequenceRunStepRepository history,
            SequenceRunWaitRepository waits,
            SequenceRepository sequences,
            SequenceDefinitionCache definitions,
            ContactService contacts,
            StepExecutors executors,
            EventService events,
            ApplicationEventPublisher publisher,
            Clock clock,
            LibreOutboxProperties properties) {
        this.runs = runs;
        this.history = history;
        this.waits = waits;
        this.sequences = sequences;
        this.definitions = definitions;
        this.contacts = contacts;
        this.executors = executors;
        this.events = events;
        this.publisher = publisher;
        this.clock = clock;
        this.maxSteps = properties.sequences().maxStepsPerRun();
    }

    /** Enters and executes a step (an external step is only entered; its worker executes it). */
    public StepDecision execute(UUID workspaceId, UUID runId, String stepKey) {
        Optional<SequenceRun> locked = lockOpen(workspaceId, runId);

        if (locked.isEmpty()) {
            return StepDecision.ended();
        }

        SequenceRun run = locked.get();
        Instant now = clock.instant();
        Optional<ContactSnapshot> contact = liveContact(run, now);

        if (contact.isEmpty()) {
            return StepDecision.ended();
        }

        if (run.getStepCount() >= maxSteps) {
            run.end(RunStatus.FAILED, STEP_LIMIT, now);

            return StepDecision.ended();
        }

        run.enterStep(stepKey);
        StepContext context = context(run, stepKey, contact.get(), 0, now);
        StepExecutor executor = executors.of(context.step().type());

        if (context.step().type() != StepType.WAIT_FOR_EVENT) {
            run.startNonWaitStep(now);
        }

        if (executor.external()) {
            return StepDecision.proceed(Map.of(ProcessVariables.ATTEMPT, 0));
        }

        return apply(run, context, executor.execute(context));
    }

    /** Completes a step that paused the run (a delay, a wait) with the outcome it woke with. */
    public StepDecision resume(UUID workspaceId, UUID runId, String stepKey, StepOutcome outcome) {
        return resume(workspaceId, runId, stepKey, run -> outcome);
    }

    /**
     * Completes a {@code WAIT_FOR_EVENT} step whose timeout fired. Before taking the timeout branch
     * the run's stored events are checked once more (as when the wait was registered), so an event
     * stored in the wait's segment before the timeout still resumes the run with {@code received}
     * even if its live match was missed.
     */
    public StepDecision timeOut(UUID workspaceId, UUID runId, String stepKey) {
        return resume(workspaceId, runId, stepKey, run -> receivedEarlier(run, stepKey));
    }

    private StepDecision resume(
            UUID workspaceId,
            UUID runId,
            String stepKey,
            Function<SequenceRun, StepOutcome> outcomeOf) {
        Optional<SequenceRun> locked = lockOpen(workspaceId, runId);

        if (locked.isEmpty()) {
            return StepDecision.ended();
        }

        SequenceRun run = locked.get();
        Instant now = clock.instant();
        waits.deleteOfRun(workspaceId, runId);
        Optional<ContactSnapshot> contact = liveContact(run, now);

        if (contact.isEmpty()) {
            return StepDecision.ended();
        }

        StepOutcome outcome = outcomeOf.apply(run);

        if (outcome == StepOutcome.TIMED_OUT) {
            run.waitResolved(now);
        }

        run.resume();
        StepContext context = context(run, stepKey, contact.get(), 0, now);

        return apply(run, context, executors.of(context.step().type()).resume(context, outcome));
    }

    /** {@code RECEIVED} when a stored event of the wait's segment is still unconsumed. */
    private StepOutcome receivedEarlier(SequenceRun run, String stepKey) {
        if (run.getStatus() != RunStatus.WAITING
                || run.getWaitingEvent() == null
                || !stepKey.equals(run.getCurrentStep())) {
            return StepOutcome.TIMED_OUT;
        }

        Optional<EventRecorded> earlier = SequenceTriggers.earlierEvent(events, run);

        if (earlier.isEmpty() || !run.consume(earlier.get().eventUuid())) {
            return StepOutcome.TIMED_OUT;
        }

        run.receive(SequenceTriggers.snapshot(earlier.get()));
        run.waitResolved(clock.instant());

        return StepOutcome.RECEIVED;
    }

    /**
     * Prepares the execution of an external step. Empty when the run is no longer open, has expired
     * or lost its contact (the run is ended then); the caller ends the process instance.
     */
    public Optional<StepContext> prepareExternal(
            UUID workspaceId, UUID runId, String stepKey, int attempt) {
        Instant now = clock.instant();

        return lockOpen(workspaceId, runId)
                .flatMap(run ->
                        liveContact(run, now)
                                .map(contact -> context(run, stepKey, contact, attempt, now)));
    }

    /** Applies the result of an external step executed with the prepared context. */
    public StepDecision completeExternal(StepContext context, StepResult result) {
        Optional<SequenceRun> locked = lockOpen(context.workspaceId(), context.runId());

        if (locked.isEmpty()) {
            return StepDecision.ended();
        }

        SequenceRun run = locked.get();
        run.resume();

        return apply(run, context.withNow(clock.instant()), result);
    }

    /** Ends the run after its {@code maxLifetime} (the engine's lifetime timer fired). */
    public void expire(UUID workspaceId, UUID runId) {
        lockOpen(workspaceId, runId).ifPresent(run -> end(run, RunStatus.EXPIRED, EXPIRED));
    }

    /** Ends the run as failed after the engine gave up retrying one of its jobs. */
    public void fail(UUID workspaceId, UUID runId) {
        lockOpen(workspaceId, runId).ifPresent(run -> end(run, RunStatus.FAILED, ERROR));
    }

    private void end(SequenceRun run, RunStatus status, String reason) {
        run.end(status, reason, clock.instant());
        waits.deleteOfRun(run.getWorkspaceId(), run.getId());
    }

    private Optional<SequenceRun> lockOpen(UUID workspaceId, UUID runId) {
        return runs.findLockedByIdAndWorkspaceId(runId, workspaceId)
                .filter(run -> run.getStatus().isOpen());
    }

    /**
     * The run's contact, unless the run expired or its contact is gone; ends the run in those
     * cases.
     */
    private Optional<ContactSnapshot> liveContact(SequenceRun run, Instant now) {
        if (run.getExpiresAt() != null && !now.isBefore(run.getExpiresAt())) {
            end(run, RunStatus.EXPIRED, EXPIRED);

            return Optional.empty();
        }

        Optional<ContactSnapshot> contact = contact(run);

        if (contact.isEmpty()) {
            end(run, RunStatus.CANCELLED, CONTACT_DELETED);
        }

        return contact;
    }

    private Optional<ContactSnapshot> contact(SequenceRun run) {
        return run.getContactId() == null
                ? Optional.empty()
                : contacts.find(run.getWorkspaceId(), run.getContactId());
    }

    /** Records the result and applies it to the run; returns what the process does next. */
    private StepDecision apply(SequenceRun run, StepContext context, StepResult result) {
        Instant now = context.now();
        record(run, context.step(), result, now);

        return switch (result) {
            case StepResult.Advance advance -> advance(run, advance, now);
            case StepResult.Sleep sleep -> {
                run.sleepUntil(sleep.wakeAt());

                yield StepDecision.proceed(
                        Map.of(ProcessVariables.WAKE_AT, Date.from(sleep.wakeAt())));
            }
            case StepResult.Wait wait -> {
                run.waitForEvent(wait.event(), wait.timeoutAt());
                SequenceRunWait registered =
                        new SequenceRunWait(run, wait.event(), wait.timeoutAt());
                waits.save(registered);
                publisher.publishEvent(registered);

                yield StepDecision.proceed(
                        Map.of(ProcessVariables.TIMEOUT_AT, Date.from(wait.timeoutAt())));
            }
            case StepResult.Retry retry -> {
                run.sleepUntil(retry.wakeAt());

                yield StepDecision.proceed(
                        Map.of(
                                ProcessVariables.OUTCOME,
                                ProcessVariables.RETRY,
                                ProcessVariables.RETRY_AT,
                                Date.from(retry.wakeAt()),
                                ProcessVariables.ATTEMPT,
                                context.attempt() + 1));
            }
            case StepResult.End end -> {
                run.end(end.status(), end.reason(), now);

                yield StepDecision.ended();
            }
        };
    }

    /** Continues with the branch of the outcome; a missing branch ends the run. */
    private static StepDecision advance(SequenceRun run, StepResult.Advance advance, Instant now) {
        if (advance.next() != null) {
            return StepDecision.proceed(Map.of(ProcessVariables.OUTCOME, advance.outcome().name()));
        }

        boolean failed = advance.outcome() == StepOutcome.FAILED;
        run.end(failed ? RunStatus.FAILED : RunStatus.COMPLETED, failed ? STEP_FAILED : null, now);

        return StepDecision.ended();
    }

    private void record(SequenceRun run, StepDefinition step, StepResult result, Instant now) {
        history.save(
                new SequenceRunStep(
                        run,
                        run.nextSequence(),
                        run.getCurrentStep(),
                        step.type(),
                        result.outcome(),
                        result.detail(),
                        now));
    }

    private StepContext context(
            SequenceRun run, String stepKey, ContactSnapshot contact, int attempt, Instant now) {
        StepDefinition step =
                definitions.definition(run.getWorkspaceId(), run.getVersionId()).step(stepKey);

        if (step == null) {
            throw new IllegalStateException("Unknown step " + stepKey + " of run " + run.getId());
        }

        return new StepContext(
                run.getWorkspaceId(),
                run.getSequenceId(),
                sequenceKey(run),
                run.getId(),
                stepKey,
                step,
                run.getStepCount(),
                attempt,
                contact,
                run.getEventSnapshot(),
                run.getRunData(),
                now);
    }

    private String sequenceKey(SequenceRun run) {
        return sequences
                .findByIdAndWorkspaceId(run.getSequenceId(), run.getWorkspaceId())
                .map(Sequence::getKey)
                .orElseThrow();
    }
}
