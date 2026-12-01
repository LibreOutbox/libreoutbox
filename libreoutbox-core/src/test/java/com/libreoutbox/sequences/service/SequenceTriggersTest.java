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
import com.libreoutbox.sequences.engine.SequenceEngine;
import com.libreoutbox.sequences.entity.SequenceRunWait;
import com.libreoutbox.sequences.model.SequenceStatus;
import com.libreoutbox.sequences.model.TriggerType;
import com.libreoutbox.sequences.repository.SequenceRepository;
import com.libreoutbox.sequences.repository.SequenceRunRepository;
import com.libreoutbox.sequences.repository.SequenceRunWaitRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

class SequenceTriggersTest {
    private static final Instant NOW = Instant.parse("2026-11-29T10:00:00Z");
    private static final UUID WORKSPACE = UUID.fromString("018f0000-0000-7000-8000-000000000001");
    private static final UUID SEQUENCE = UUID.fromString("018f0000-0000-7000-8000-0000000000f1");

    private final SequenceRepository sequences = mock(SequenceRepository.class);
    private final SequenceRunWaitRepository waits = mock(SequenceRunWaitRepository.class);
    private final SequenceEnrolment enrolment = mock(SequenceEnrolment.class);
    private final SequenceTriggers triggers =
            new SequenceTriggers(
                    sequences,
                    mock(SequenceRunRepository.class),
                    waits,
                    enrolment,
                    mock(SequenceEngine.class),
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
        verify(enrolment).enrol(any(), any(), any(), any(), any(), any());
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

    private static UUID contact(int index) {
        return new UUID(0x018f000000007000L, 0x8000000000000000L + index);
    }

    private static EventRecorded event(String name, UUID contactId) {
        return new EventRecorded(
                WORKSPACE, "evt", UUID.randomUUID(), name, contactId, null, Map.of(), NOW);
    }
}
