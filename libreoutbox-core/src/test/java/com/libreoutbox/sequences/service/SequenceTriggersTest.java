// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.events.model.EventRecorded;
import com.libreoutbox.events.service.EventService;
import com.libreoutbox.sequences.engine.SequenceEngine;
import com.libreoutbox.sequences.entity.Sequence;
import com.libreoutbox.sequences.entity.SequenceRun;
import com.libreoutbox.sequences.entity.SequenceRunWait;
import com.libreoutbox.sequences.entity.SequenceVersion;
import com.libreoutbox.sequences.model.RunStatus;
import com.libreoutbox.sequences.model.SequenceStatus;
import com.libreoutbox.sequences.model.TriggerType;
import com.libreoutbox.sequences.repository.SequenceRepository;
import com.libreoutbox.sequences.repository.SequenceRunRepository;
import com.libreoutbox.sequences.repository.SequenceRunWaitRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

class SequenceTriggersTest {
    private static final Instant NOW = Instant.parse("2026-11-29T10:00:00Z");
    private static final UUID WORKSPACE = UUID.fromString("018f0000-0000-7000-8000-000000000001");
    private static final UUID SEQUENCE = UUID.fromString("018f0000-0000-7000-8000-0000000000f1");

    private final SequenceRepository sequences = mock(SequenceRepository.class);
    private final SequenceRunWaitRepository waits = mock(SequenceRunWaitRepository.class);
    private final SequenceEnrolment enrolment = mock(SequenceEnrolment.class);
    private final SequenceRunRepository runs = mock(SequenceRunRepository.class);
    private final SequenceEngine engine = mock(SequenceEngine.class);
    private final EventService events = mock(EventService.class);
    private final SequenceTriggers triggers =
            new SequenceTriggers(
                    sequences,
                    runs,
                    waits,
                    enrolment,
                    engine,
                    events,
                    Clock.fixed(NOW, ZoneOffset.UTC),
                    mock(PlatformTransactionManager.class));

    @Test
    void given_batchOfEventsNothingReactsTo_when_match_then_oneQueryOfEachKindAndNoWork() {
        // GIVEN
        List<EventRecorded> events =
                IntStream.range(0, 200)
                        .mapToObj(index -> event("email.sent", contact(index)))
                        .toList();

        // WHEN
        List<SequenceTriggers.Work> work = triggers.match(events);

        // THEN
        assertThat(work).isEmpty();
        verify(sequences, times(1))
                .findTriggered(WORKSPACE, SequenceStatus.ACTIVE, TriggerType.EVENT, "email.sent");
        verify(waits, times(1)).findByWorkspaceIdAndEventNameAndContactIdIn(any(), any(), any());
    }

    @Test
    void given_moreContactsThanOneQuery_when_match_then_waitsQueriedInChunks() {
        // GIVEN
        int count = SequenceTriggers.CONTACTS_PER_QUERY + 1;
        List<EventRecorded> events =
                IntStream.range(0, count)
                        .mapToObj(index -> event("email.sent", contact(index)))
                        .toList();

        // WHEN
        triggers.match(events);

        // THEN
        verify(waits, times(2)).findByWorkspaceIdAndEventNameAndContactIdIn(any(), any(), any());
    }

    @Test
    void given_waitAndTriggeredSequence_when_matchAndApply_then_onlyMatchingEventsGetWork() {
        // GIVEN
        SequenceRunWait wait = mock(SequenceRunWait.class);
        when(wait.getContactId()).thenReturn(contact(1));
        when(wait.matches(null, NOW)).thenReturn(true);
        when(waits.findByWorkspaceIdAndEventNameAndContactIdIn(any(), any(), any()))
                .thenReturn(List.of(wait));
        when(sequences.findTriggered(WORKSPACE, SequenceStatus.ACTIVE, TriggerType.EVENT, "signup"))
                .thenReturn(List.of(SEQUENCE));
        EventRecorded waited = event("plan.upgraded", contact(1));
        EventRecorded other = event("plan.upgraded", contact(2));
        EventRecorded signup = event("signup", contact(3));

        // WHEN
        List<SequenceTriggers.Work> work = triggers.match(List.of(waited, other, signup));
        triggers.apply(work);

        // THEN
        assertThat(work).extracting(SequenceTriggers.Work::event).containsExactly(waited, signup);
        assertThat(work.get(0).resumes()).containsExactly(wait);
        assertThat(work.get(1).sequenceIds()).containsExactly(SEQUENCE);
        verify(enrolment).enrol(any(), any(), any(), any(), any());
    }

    @Test
    void given_eventWithoutContact_when_match_then_nothingQueried() {
        // GIVEN
        EventRecorded workspaceEvent = event("system.tick", null);

        // WHEN
        List<SequenceTriggers.Work> work = triggers.match(List.of(workspaceEvent));

        // THEN
        assertThat(work).isEmpty();
        verify(sequences, never()).findTriggered(any(), any(), any(), anyString());
    }

    @Test
    void given_runWithoutSegmentStart_when_earlierEvent_then_liveOnlyWithoutQuery() {
        // GIVEN
        SequenceRun run = waitingRun(null);

        // WHEN
        Optional<EventRecorded> earlier = SequenceTriggers.earlierEvent(events, run);

        // THEN
        assertThat(earlier).isEmpty();
        verify(events, never()).firstForWait(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void given_runWithSegment_when_earlierEvent_then_queriedFromSegmentStartToTimeout() {
        // GIVEN
        Instant since = NOW.minus(Duration.ofHours(1));
        SequenceRun run = waitingRun(since);
        UUID consumed = UUID.randomUUID();
        run.consume(consumed);
        EventRecorded stored = event("order.paid", contact(1));
        when(events.firstForWait(
                        WORKSPACE,
                        contact(1),
                        "order.paid",
                        "order-7",
                        since,
                        NOW.plus(Duration.ofDays(1)),
                        List.of(consumed)))
                .thenReturn(Optional.of(stored));

        // WHEN
        Optional<EventRecorded> earlier = SequenceTriggers.earlierEvent(events, run);

        // THEN
        assertThat(earlier).contains(stored);
    }

    @Test
    void given_storedAndIncomingEventsMatch_when_apply_then_oldestStoredEventIsUsed() {
        // GIVEN
        SequenceRun run = waitingRun(NOW.minus(Duration.ofHours(1)));
        SequenceRunWait wait = new SequenceRunWait(run, "order.paid", run.getWakeAt());
        EventRecorded stored = event("order.paid", contact(1));
        EventRecorded incoming = event("order.paid", contact(1));
        when(events.firstForWait(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Optional.of(stored));
        when(engine.receive(WORKSPACE, run.getId(), "wait")).thenReturn(true);

        // WHEN
        triggers.apply(List.of(new SequenceTriggers.Work(incoming, List.of(wait), List.of())));

        // THEN
        assertThat(run.excludedEvents()).containsExactly(stored.eventUuid());
        assertThat(run.getStatus()).isEqualTo(RunStatus.ACTIVE);
        assertThat(run.getEventsSince()).isEqualTo(NOW);
        verify(waits).deleteOfRun(WORKSPACE, run.getId());
    }

    @Test
    void given_nothingStored_when_apply_then_incomingEventIsUsedOnce() {
        // GIVEN
        SequenceRun run = waitingRun(NOW.minus(Duration.ofHours(1)));
        SequenceRunWait wait = new SequenceRunWait(run, "order.paid", run.getWakeAt());
        EventRecorded incoming = event("order.paid", contact(1));
        run.consume(incoming.eventUuid());
        when(events.firstForWait(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Optional.empty());

        // WHEN
        triggers.apply(List.of(new SequenceTriggers.Work(incoming, List.of(wait), List.of())));

        // THEN
        assertThat(run.getStatus()).isEqualTo(RunStatus.WAITING);
        verify(engine, never()).receive(any(), any(), any());
    }

    @Test
    void given_waitRegisteredWhileEventUncommitted_when_recheck_then_resumedFromStoredEvent() {
        // GIVEN
        SequenceRun run = waitingRun(NOW.minus(Duration.ofHours(1)));
        SequenceRunWait late = new SequenceRunWait(run, "order.paid", run.getWakeAt());
        EventRecorded paid = event("order.paid", contact(1), "order-7");
        when(waits.findByWorkspaceIdAndEventNameAndContactIdIn(any(), any(), any()))
                .thenReturn(List.of())
                .thenReturn(List.of(late));
        List<SequenceTriggers.Work> work = triggers.match(List.of(paid));
        when(events.firstForWait(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Optional.of(paid));
        when(engine.receive(WORKSPACE, run.getId(), "wait")).thenReturn(true);

        // WHEN
        triggers.apply(work);
        triggers.recheck(List.of(paid), work);

        // THEN
        assertThat(work).isEmpty();
        assertThat(run.excludedEvents()).containsExactly(paid.eventUuid());
        assertThat(run.getStatus()).isEqualTo(RunStatus.ACTIVE);
        verify(engine).receive(WORKSPACE, run.getId(), "wait");
    }

    @Test
    void given_waitAlreadyResumedOrUncorrelated_when_recheck_then_notLockedAgain() {
        // GIVEN
        SequenceRun resumedRun = waitingRun(NOW.minus(Duration.ofHours(1)));
        SequenceRunWait resumed =
                new SequenceRunWait(resumedRun, "order.paid", resumedRun.getWakeAt());
        SequenceRun otherRun = waitingRun(NOW.minus(Duration.ofHours(1)));
        ReflectionTestUtils.setField(otherRun, "correlationKey", "order-8");
        SequenceRunWait uncorrelated =
                new SequenceRunWait(otherRun, "order.paid", otherRun.getWakeAt());
        EventRecorded paid = event("order.paid", contact(1), "order-7");
        when(waits.findByWorkspaceIdAndEventNameAndContactIdIn(any(), any(), any()))
                .thenReturn(List.of(resumed, uncorrelated));
        List<SequenceTriggers.Work> applied =
                List.of(new SequenceTriggers.Work(paid, List.of(resumed), List.of()));

        // WHEN
        triggers.recheck(List.of(paid), applied);

        // THEN
        verify(runs, never()).findLockedByIdAndWorkspaceId(any(), any());
    }

    @Test
    void given_onlyEventsWithoutContact_when_recheck_then_nothingQueried() {
        // GIVEN
        EventRecorded workspaceEvent = event("system.tick", null);

        // WHEN
        triggers.recheck(List.of(workspaceEvent), List.of());

        // THEN
        verify(waits, never()).findByWorkspaceIdAndEventNameAndContactIdIn(any(), any(), any());
    }

    /** A run of contact 1 waiting in step {@code wait} for {@code order.paid} until a day later. */
    private SequenceRun waitingRun(Instant eventsSince) {
        Sequence sequence = new Sequence(WORKSPACE, "orders", "Orders", null);
        ReflectionTestUtils.setField(sequence, "id", SEQUENCE);
        SequenceVersion version = new SequenceVersion(sequence, 1, null, "definition:1");
        SequenceRun run =
                new SequenceRun(
                        version,
                        contact(1),
                        "wait",
                        Map.of(),
                        "order-7",
                        Map.of(),
                        NOW.minus(Duration.ofHours(2)),
                        null);
        ReflectionTestUtils.setField(run, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(run, "eventsSince", eventsSince);
        run.enterStep("wait");
        run.waitForEvent("order.paid", NOW.plus(Duration.ofDays(1)));
        when(runs.findLockedByIdAndWorkspaceId(run.getId(), WORKSPACE))
                .thenReturn(Optional.of(run));

        return run;
    }

    private static UUID contact(int index) {
        return new UUID(0x018f000000007000L, 0x8000000000000000L + index);
    }

    private static EventRecorded event(String name, UUID contactId) {
        return event(name, contactId, null);
    }

    private static EventRecorded event(String name, UUID contactId, String correlationKey) {
        return new EventRecorded(
                WORKSPACE,
                "evt",
                UUID.randomUUID(),
                name,
                contactId,
                correlationKey,
                Map.of(),
                NOW,
                NOW);
    }
}
