// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.libreoutbox.audiences.model.AudienceBatch;
import com.libreoutbox.audiences.service.AudienceEvaluationService;
import com.libreoutbox.audiences.service.AudienceService;
import com.libreoutbox.common.config.TestProperties;
import com.libreoutbox.sequences.entity.Sequence;
import com.libreoutbox.sequences.entity.SequenceVersion;
import com.libreoutbox.sequences.model.SequenceDefinition;
import com.libreoutbox.sequences.model.SequenceStatus;
import com.libreoutbox.sequences.model.TriggerDefinition;
import com.libreoutbox.sequences.model.TriggerType;
import com.libreoutbox.sequences.repository.SequenceRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class SequenceSchedulerTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-03-02T09:00:00Z");

    @Mock private SequenceRepository sequences;
    @Mock private SequenceEnrolment enrolment;
    @Mock private AudienceService audiences;
    @Mock private AudienceEvaluationService evaluation;
    @Mock private Clock clock;

    private SequenceScheduler scheduler;
    private final List<Sequence> all = new ArrayList<>();
    private final List<Sequence> fired = new ArrayList<>();

    @BeforeEach
    void setUp() {
        scheduler =
                new SequenceScheduler(
                        sequences,
                        enrolment,
                        audiences,
                        evaluation,
                        clock,
                        TestProperties.defaults());
    }

    @Test
    void given_twoDueMultiBatchSchedules_when_fireNextRepeatedly_then_sequencesTakeTurns() {
        // GIVEN
        Sequence first = scheduled("first", NOW.minus(Duration.ofHours(2)));
        Sequence second = scheduled("second", NOW.minus(Duration.ofHours(1)));
        when(clock.instant())
                .thenReturn(NOW, NOW.plusSeconds(1), NOW.plusSeconds(2), NOW.plusSeconds(3));
        when(sequences.findDueSchedules(eq(SequenceStatus.ACTIVE), any(), eq(Limit.of(1))))
                .thenAnswer(invocation -> earliestDue(invocation.getArgument(1)));
        when(evaluation.eligibleAfter(eq(WORKSPACE), eq(Map.of()), any(), anyInt()))
                .thenReturn(new AudienceBatch(List.of(), UUID.randomUUID(), false));

        // WHEN
        for (int fire = 0; fire < 4; fire++) {
            scheduler.fireNext();
        }

        // THEN
        assertThat(fired).containsExactly(first, second, first, second);
        assertThat(first.getScheduleCursor()).isNotNull();
        assertThat(first.getNextScheduledAt()).isEqualTo(NOW.plusSeconds(2));
    }

    @Test
    void given_lastBatchOfFire_when_fireNext_then_nextFireTimeAndCursorCleared() {
        // GIVEN
        Sequence sequence = scheduled("weekly", NOW.minus(Duration.ofHours(1)));
        sequence.continueSchedule(UUID.randomUUID(), NOW.minus(Duration.ofMinutes(1)));
        when(clock.instant()).thenReturn(NOW);
        when(sequences.findDueSchedules(eq(SequenceStatus.ACTIVE), any(), eq(Limit.of(1))))
                .thenAnswer(invocation -> earliestDue(invocation.getArgument(1)));
        when(evaluation.eligibleAfter(eq(WORKSPACE), eq(Map.of()), any(), anyInt()))
                .thenReturn(new AudienceBatch(List.of(), UUID.randomUUID(), true));

        // WHEN
        boolean found = scheduler.fireNext();

        // THEN
        assertThat(found).isTrue();
        assertThat(sequence.getScheduleCursor()).isNull();
        assertThat(sequence.getNextScheduledAt()).isAfter(NOW);
    }

    private List<Sequence> earliestDue(Instant now) {
        List<Sequence> due =
                all.stream()
                        .filter(sequence -> !sequence.getNextScheduledAt().isAfter(now))
                        .sorted(Comparator.comparing(Sequence::getNextScheduledAt))
                        .limit(1)
                        .toList();
        fired.addAll(due);

        return due;
    }

    private Sequence scheduled(String key, Instant due) {
        Sequence sequence = new Sequence(WORKSPACE, key, key, null);
        ReflectionTestUtils.setField(sequence, "id", UUID.randomUUID());
        sequence.setDraft(
                new SequenceDefinition(
                        new TriggerDefinition(
                                TriggerType.SCHEDULE, null, "0 0 9 * * MON", "UTC", null, null),
                        "start",
                        null,
                        null,
                        Map.of(),
                        null),
                key + "-hash");
        SequenceVersion version = new SequenceVersion(sequence, 1, null, key + ":1");
        sequence.publish(version);
        sequence.schedule(due);
        when(enrolment.publishedVersion(sequence)).thenReturn(version);
        all.add(sequence);

        return sequence;
    }
}
