// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.config.TestProperties;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.model.ContactStatus;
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
import com.libreoutbox.sequences.entity.SequenceVersion;
import com.libreoutbox.sequences.model.RunStatus;
import com.libreoutbox.sequences.model.SequenceDefinition;
import com.libreoutbox.sequences.model.StepContext;
import com.libreoutbox.sequences.model.StepDecision;
import com.libreoutbox.sequences.model.StepDefinition;
import com.libreoutbox.sequences.model.StepOutcome;
import com.libreoutbox.sequences.model.StepResult;
import com.libreoutbox.sequences.model.StepType;
import com.libreoutbox.sequences.model.TriggerDefinition;
import com.libreoutbox.sequences.model.TriggerType;
import com.libreoutbox.sequences.repository.SequenceRepository;
import com.libreoutbox.sequences.repository.SequenceRunRepository;
import com.libreoutbox.sequences.repository.SequenceRunStepRepository;
import com.libreoutbox.sequences.repository.SequenceRunWaitRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

class SequenceStepRunnerTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID CONTACT_ID = UUID.randomUUID();
    private static final ContactSnapshot CONTACT =
            new ContactSnapshot(
                    CONTACT_ID,
                    WORKSPACE,
                    "ada@example.com",
                    null,
                    true,
                    ContactStatus.ACTIVE,
                    Map.of(),
                    NOW,
                    NOW);

    private final SequenceRunRepository runs = mock(SequenceRunRepository.class);
    private final SequenceRunStepRepository history = mock(SequenceRunStepRepository.class);
    private final SequenceRunWaitRepository waits = mock(SequenceRunWaitRepository.class);
    private final SequenceRepository sequences = mock(SequenceRepository.class);
    private final SequenceDefinitionCache definitions = mock(SequenceDefinitionCache.class);
    private final ContactService contacts = mock(ContactService.class);
    private final StepExecutor executor = mock(StepExecutor.class);
    private final StepExecutors executors = mock(StepExecutors.class);
    private final EventService events = mock(EventService.class);
    private final SequenceStepRunner runner =
            new SequenceStepRunner(
                    runs,
                    history,
                    waits,
                    sequences,
                    definitions,
                    contacts,
                    executors,
                    events,
                    mock(ApplicationEventPublisher.class),
                    Clock.fixed(NOW, ZoneOffset.UTC),
                    TestProperties.defaults());

    private SequenceRun run(Instant expiresAt) {
        Sequence sequence = new Sequence(WORKSPACE, "onboarding", "Onboarding", null);
        SequenceVersion version = new SequenceVersion(sequence, 1, null, "definition:1");
        SequenceRun run =
                new SequenceRun(
                        version, CONTACT_ID, "step", Map.of(), "order-7", Map.of(), NOW, expiresAt);
        ReflectionTestUtils.setField(run, "id", UUID.randomUUID());
        when(runs.findLockedByIdAndWorkspaceId(run.getId(), WORKSPACE))
                .thenReturn(Optional.of(run));
        when(sequences.findByIdAndWorkspaceId(any(), any())).thenReturn(Optional.of(sequence));
        when(contacts.find(WORKSPACE, CONTACT_ID)).thenReturn(Optional.of(CONTACT));
        when(definitions.definition(any(), any()))
                .thenReturn(
                        new SequenceDefinition(
                                new TriggerDefinition(
                                        TriggerType.MANUAL, null, null, null, null, null),
                                "step",
                                null,
                                null,
                                Map.of("step", step()),
                                null));
        when(executors.of(StepType.WEBHOOK)).thenReturn(executor);

        return run;
    }

    private static StepDefinition step() {
        return new StepDefinition(
                StepType.WEBHOOK,
                null,
                "next",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                "crm",
                null,
                null,
                null,
                null);
    }

    private StepDecision execute(SequenceRun run, StepResult result) {
        when(executor.execute(any())).thenReturn(result);

        return runner.execute(WORKSPACE, run.getId(), "step");
    }

    @Test
    void given_endedRun_when_execute_then_processEndsWithoutChanges() {
        // GIVEN
        SequenceRun run = run(null);
        run.end(RunStatus.CANCELLED, "cancelled", NOW);

        // WHEN
        StepDecision decision = runner.execute(WORKSPACE, run.getId(), "step");

        // THEN
        assertThat(decision.runEnded()).isTrue();
        assertThat(run.getExitReason()).isEqualTo("cancelled");
        verify(history, never()).save(any());
    }

    @Test
    void given_expiredRunOrMissingContact_when_execute_then_runEnds() {
        // GIVEN
        SequenceRun expired = run(NOW);
        SequenceRun orphan = run(null);
        when(contacts.find(WORKSPACE, CONTACT_ID)).thenReturn(Optional.empty());

        // WHEN
        StepDecision first = runner.execute(WORKSPACE, expired.getId(), "step");

        // THEN
        assertThat(first.runEnded()).isTrue();
        assertThat(expired.getStatus()).isEqualTo(RunStatus.EXPIRED);
        assertThat(runner.execute(WORKSPACE, orphan.getId(), "step").runEnded()).isTrue();
        assertThat(orphan.getStatus()).isEqualTo(RunStatus.CANCELLED);
        assertThat(orphan.getExitReason()).isEqualTo(SequenceStepRunner.CONTACT_DELETED);
    }

    @Test
    void given_runAtStepLimit_when_execute_then_runFails() {
        // GIVEN
        SequenceRun run = run(null);
        when(executor.external()).thenReturn(true);

        for (int step = 0; step < TestProperties.defaults().sequences().maxStepsPerRun(); step++) {
            runner.execute(WORKSPACE, run.getId(), "step");
        }

        // WHEN
        StepDecision decision = runner.execute(WORKSPACE, run.getId(), "step");

        // THEN
        assertThat(decision.runEnded()).isTrue();
        assertThat(run.getStatus()).isEqualTo(RunStatus.FAILED);
        assertThat(run.getExitReason()).isEqualTo(SequenceStepRunner.STEP_LIMIT);
    }

    @Test
    void given_externalStep_when_execute_then_onlyEnteredWithFirstAttempt() {
        // GIVEN
        SequenceRun run = run(null);
        when(executor.external()).thenReturn(true);

        // WHEN
        StepDecision decision = runner.execute(WORKSPACE, run.getId(), "step");

        // THEN
        assertThat(decision).isEqualTo(StepDecision.proceed(Map.of(ProcessVariables.ATTEMPT, 0)));
        assertThat(run.getStepCount()).isEqualTo(1);
        verify(executor, never()).execute(any());
    }

    @ParameterizedTest
    @CsvSource({"SENT, next, false, ACTIVE", "SENT, , true, COMPLETED", "FAILED, , true, FAILED"})
    void given_advance_when_execute_then_branchOrRunEnd(
            StepOutcome outcome, String next, boolean ended, RunStatus status) {
        // GIVEN
        SequenceRun run = run(null);

        // WHEN
        StepDecision decision = execute(run, new StepResult.Advance(outcome, next, "message 1"));

        // THEN
        assertThat(decision.runEnded()).isEqualTo(ended);
        assertThat(run.getStatus()).isEqualTo(status);
        ArgumentCaptor<SequenceRunStep> recorded = ArgumentCaptor.forClass(SequenceRunStep.class);
        verify(history).save(recorded.capture());
        assertThat(recorded.getValue().getOutcome()).isEqualTo(outcome);

        if (!ended) {
            assertThat(decision.variables()).containsEntry(ProcessVariables.OUTCOME, "SENT");
        }
    }

    @Test
    void given_pausingResults_when_execute_then_timerVariablesAndReadModel() {
        // GIVEN
        SequenceRun sleeping = run(null);
        SequenceRun waiting = run(null);
        SequenceRun retrying = run(null);
        Instant later = NOW.plus(Duration.ofHours(1));

        // WHEN
        StepDecision sleep =
                execute(
                        sleeping,
                        new StepResult.Sleep(
                                StepOutcome.DELAYED, later, StepOutcome.ELAPSED, null));
        StepDecision wait = execute(waiting, new StepResult.Wait("order.paid", later, null));
        StepDecision retry = execute(retrying, new StepResult.Retry(later, "HTTP 503"));

        // THEN
        assertThat(sleep.variables()).containsEntry(ProcessVariables.WAKE_AT, Date.from(later));
        assertThat(sleeping.getWakeAt()).isEqualTo(later);
        assertThat(wait.variables()).containsEntry(ProcessVariables.TIMEOUT_AT, Date.from(later));
        assertThat(waiting.getStatus()).isEqualTo(RunStatus.WAITING);
        assertThat(waiting.isWaitingFor("step", "order.paid")).isTrue();
        ArgumentCaptor<SequenceRunWait> saved = ArgumentCaptor.forClass(SequenceRunWait.class);
        verify(waits).save(saved.capture());
        assertThat(saved.getValue().getCorrelationKey()).isEqualTo("order-7");
        assertThat(saved.getValue().matches("order-7", NOW)).isTrue();
        assertThat(saved.getValue().matches("order-8", NOW)).isFalse();
        assertThat(saved.getValue().matches("order-7", later)).isFalse();
        assertThat(retry.variables())
                .containsEntry(ProcessVariables.OUTCOME, ProcessVariables.RETRY)
                .containsEntry(ProcessVariables.ATTEMPT, 1)
                .containsEntry(ProcessVariables.RETRY_AT, Date.from(later));
    }

    @Test
    void given_endResult_when_execute_then_runEndsWithReason() {
        // GIVEN
        SequenceRun run = run(null);

        // WHEN
        StepDecision decision =
                execute(
                        run,
                        new StepResult.End(RunStatus.EXITED, StepOutcome.EXITED, "done", null));

        // THEN
        assertThat(decision.runEnded()).isTrue();
        assertThat(run.getStatus()).isEqualTo(RunStatus.EXITED);
        assertThat(run.getExitReason()).isEqualTo("done");
    }

    @Test
    void given_pausedStep_when_resume_then_waitsDeletedAndExecutorResumes() {
        // GIVEN
        SequenceRun run = run(null);
        run.waitForEvent("order.paid", NOW.plusSeconds(60));
        when(executor.resume(any(), any()))
                .thenReturn(new StepResult.Advance(StepOutcome.TIMED_OUT, "next", null));

        // WHEN
        StepDecision decision =
                runner.resume(WORKSPACE, run.getId(), "step", StepOutcome.TIMED_OUT);

        // THEN
        assertThat(decision.runEnded()).isFalse();
        assertThat(run.getStatus()).isEqualTo(RunStatus.ACTIVE);
        verify(waits).deleteOfRun(WORKSPACE, run.getId());
        verify(executor).resume(any(), any());
    }

    @Test
    void given_earlierSegment_when_executeNonWaitStep_then_segmentRestartsNow() {
        // GIVEN
        SequenceRun run = run(null);
        ReflectionTestUtils.setField(run, "eventsSince", NOW.minus(Duration.ofDays(2)));

        // WHEN
        execute(run, new StepResult.Advance(StepOutcome.SENT, "next", null));

        // THEN
        assertThat(run.getEventsSince()).isEqualTo(NOW);
    }

    @Test
    void given_triggeredRun_when_executeFirstNonWaitStep_then_segmentStartsAtThatStep() {
        // GIVEN
        SequenceRun run = run(null);
        run.triggeredBy(UUID.randomUUID(), NOW.minus(Duration.ofMinutes(5)));

        // WHEN
        execute(run, new StepResult.Advance(StepOutcome.SENT, "next", null));

        // THEN
        assertThat(run.getEventsSince()).isEqualTo(NOW);
    }

    @Test
    void given_storedEventAtTimeout_when_timeOut_then_receivedWithEventConsumed() {
        // GIVEN
        SequenceRun run = run(null);
        ReflectionTestUtils.setField(run, "eventsSince", NOW.minus(Duration.ofHours(1)));
        Instant timeoutAt = NOW;
        run.waitForEvent("order.paid", timeoutAt);
        EventRecorded paid = paid(NOW.minus(Duration.ofMinutes(10)));
        when(events.firstForWait(
                        WORKSPACE,
                        CONTACT_ID,
                        "order.paid",
                        "order-7",
                        NOW.minus(Duration.ofHours(1)),
                        timeoutAt,
                        List.of(run.getId())))
                .thenReturn(Optional.of(paid));
        when(executor.resume(any(), any()))
                .thenReturn(new StepResult.Advance(StepOutcome.RECEIVED, "next", null));

        // WHEN
        StepDecision decision = runner.timeOut(WORKSPACE, run.getId(), "step");

        // THEN
        verify(executor).resume(any(), eq(StepOutcome.RECEIVED));
        assertThat(decision.variables())
                .containsEntry(ProcessVariables.OUTCOME, StepOutcome.RECEIVED.name());
        assertThat(run.excludedEvents()).containsExactly(paid.eventUuid());
        assertThat(run.getEventSnapshot()).containsEntry("name", "order.paid");
        assertThat(run.getEventsSince()).isEqualTo(NOW);
        assertThat(run.getStatus()).isEqualTo(RunStatus.ACTIVE);
    }

    @Test
    void given_noStoredEventAtTimeout_when_timeOut_then_timedOutAndSegmentRestarts() {
        // GIVEN
        SequenceRun run = run(null);
        ReflectionTestUtils.setField(run, "eventsSince", NOW.minus(Duration.ofHours(1)));
        run.waitForEvent("order.paid", NOW);
        when(events.firstForWait(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Optional.empty());
        when(executor.resume(any(), any()))
                .thenReturn(new StepResult.Advance(StepOutcome.TIMED_OUT, "next", null));

        // WHEN
        StepDecision decision = runner.timeOut(WORKSPACE, run.getId(), "step");

        // THEN
        verify(executor).resume(any(), eq(StepOutcome.TIMED_OUT));
        assertThat(decision.variables())
                .containsEntry(ProcessVariables.OUTCOME, StepOutcome.TIMED_OUT.name());
        assertThat(run.getEventsSince()).isEqualTo(NOW);
    }

    @Test
    void given_runNoLongerWaiting_when_timeOut_then_storedEventsNotChecked() {
        // GIVEN
        SequenceRun run = run(null);
        when(executor.resume(any(), any()))
                .thenReturn(new StepResult.Advance(StepOutcome.TIMED_OUT, "next", null));

        // WHEN
        runner.timeOut(WORKSPACE, run.getId(), "step");

        // THEN
        verify(events, never()).firstForWait(any(), any(), any(), any(), any(), any(), any());
        verify(executor).resume(any(), eq(StepOutcome.TIMED_OUT));
    }

    private static EventRecorded paid(Instant storedAt) {
        return new EventRecorded(
                WORKSPACE,
                "evt-paid",
                UUID.randomUUID(),
                "order.paid",
                CONTACT_ID,
                "order-7",
                Map.of("amount", 10),
                storedAt,
                storedAt);
    }

    @Test
    void given_externalStep_when_preparedAndCompleted_then_contextAndResultApplied() {
        // GIVEN
        SequenceRun run = run(null);
        when(executor.external()).thenReturn(true);
        runner.execute(WORKSPACE, run.getId(), "step");

        // WHEN
        Optional<StepContext> context = runner.prepareExternal(WORKSPACE, run.getId(), "step", 2);
        StepDecision decision =
                runner.completeExternal(
                        context.orElseThrow(),
                        new StepResult.Advance(StepOutcome.DELIVERED, "next", "HTTP 204"));

        // THEN
        assertThat(context.get().attempt()).isEqualTo(2);
        assertThat(context.get().sequenceKey()).isEqualTo("onboarding");
        assertThat(decision.variables()).containsEntry(ProcessVariables.OUTCOME, "DELIVERED");
    }

    @Test
    void given_runEndedMeanwhile_when_externalPreparedOrCompleted_then_processEnds() {
        // GIVEN
        SequenceRun run = run(null);
        Optional<StepContext> context = runner.prepareExternal(WORKSPACE, run.getId(), "step", 0);
        run.end(RunStatus.CANCELLED, "cancelled", NOW);

        // WHEN
        StepDecision decision =
                runner.completeExternal(
                        context.orElseThrow(),
                        new StepResult.Advance(StepOutcome.DELIVERED, "next", null));

        // THEN
        assertThat(decision.runEnded()).isTrue();
        assertThat(runner.prepareExternal(WORKSPACE, run.getId(), "step", 0)).isEmpty();
    }

    @Test
    void given_openRuns_when_expiredOrFailed_then_endedWithReason() {
        // GIVEN
        List<SequenceRun> open = List.of(run(null), run(null));

        // WHEN
        runner.expire(WORKSPACE, open.get(0).getId());
        runner.fail(WORKSPACE, open.get(1).getId());

        // THEN
        assertThat(open)
                .extracting(SequenceRun::getStatus, SequenceRun::getExitReason)
                .containsExactly(
                        tuple(RunStatus.EXPIRED, SequenceStepRunner.EXPIRED),
                        tuple(RunStatus.FAILED, SequenceStepRunner.ERROR));
    }
}
