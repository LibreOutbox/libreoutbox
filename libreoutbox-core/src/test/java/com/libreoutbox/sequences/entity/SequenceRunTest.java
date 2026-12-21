// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class SequenceRunTest {
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final UUID WORKSPACE = UUID.fromString("018f0000-0000-7000-8000-000000000001");

    private static SequenceRun run() {
        Sequence sequence = new Sequence(WORKSPACE, "orders", "Orders", null);
        SequenceVersion version = new SequenceVersion(sequence, 1, null, "definition:1");
        SequenceRun run =
                new SequenceRun(
                        version, UUID.randomUUID(), "start", Map.of(), null, Map.of(), NOW, null);
        ReflectionTestUtils.setField(run, "id", UUID.randomUUID());

        return run;
    }

    @Test
    void given_newRun_when_created_then_segmentStartsAtRunStart() {
        // GIVEN
        // WHEN
        SequenceRun run = run();

        // THEN
        assertThat(run.getEventsSince()).isEqualTo(NOW);
    }

    @Test
    void
            given_triggerStoredBeforeStart_when_triggeredBy_then_segmentStartsAtTriggerAndConsumesIt() {
        // GIVEN
        SequenceRun run = run();
        UUID trigger = UUID.randomUUID();
        Instant stored = NOW.minusSeconds(3);

        // WHEN
        run.triggeredBy(trigger, stored);

        // THEN
        assertThat(run.getEventsSince()).isEqualTo(stored);
        assertThat(run.excludedEvents()).containsExactly(trigger);
    }

    @Test
    void given_noOrLaterStorageTime_when_triggeredBy_then_segmentKeepsRunStart() {
        // GIVEN
        SequenceRun withoutTime = run();
        SequenceRun later = run();

        // WHEN
        withoutTime.triggeredBy(UUID.randomUUID(), null);
        later.triggeredBy(UUID.randomUUID(), NOW.plusSeconds(1));

        // THEN
        assertThat(withoutTime.getEventsSince()).isEqualTo(NOW);
        assertThat(later.getEventsSince()).isEqualTo(NOW);
    }

    @Test
    void given_consumedEvent_when_consumedAgain_then_rejected() {
        // GIVEN
        SequenceRun run = run();
        UUID event = UUID.randomUUID();

        // WHEN
        boolean first = run.consume(event);
        boolean second = run.consume(event);

        // THEN
        assertThat(first).isTrue();
        assertThat(second).isFalse();
        assertThat(run.excludedEvents()).containsExactly(event);
    }

    @Test
    void given_nothingConsumed_when_excludedEvents_then_runIdKeepsListNonEmpty() {
        // GIVEN
        SequenceRun run = run();

        // WHEN
        // THEN
        assertThat(run.excludedEvents()).containsExactly(run.getId());
    }

    @Test
    void given_triggeredRun_when_firstNonWaitStepStarts_then_segmentRestartsAtThatStep() {
        // GIVEN
        SequenceRun run = run();
        run.triggeredBy(UUID.randomUUID(), NOW.minusSeconds(3));
        Instant delayStarted = NOW.plusSeconds(1);

        // WHEN
        run.startNonWaitStep(delayStarted);

        // THEN
        assertThat(run.getEventsSince()).isEqualTo(delayStarted);
    }

    @Test
    void given_waitResolved_when_nonWaitStepsStart_then_segmentMovesForwardOnly() {
        // GIVEN
        SequenceRun run = run();
        Instant resolved = NOW.plus(Duration.ofHours(1));
        Instant sendStarted = NOW.plus(Duration.ofHours(2));

        // WHEN
        run.waitResolved(resolved);
        Instant afterResolution = run.getEventsSince();
        run.startNonWaitStep(sendStarted);
        Instant afterSend = run.getEventsSince();
        run.startNonWaitStep(NOW);

        // THEN
        assertThat(afterResolution).isEqualTo(resolved);
        assertThat(afterSend).isEqualTo(sendStarted);
        assertThat(run.getEventsSince()).isEqualTo(sendStarted);
    }

    @Test
    void given_runWithoutEventHistory_when_segmentWouldMove_then_staysLiveOnly() {
        // GIVEN
        SequenceRun run = run();
        ReflectionTestUtils.setField(run, "eventsSince", null);

        // WHEN
        run.waitResolved(NOW.plusSeconds(5));
        run.startNonWaitStep(NOW.plusSeconds(10));

        // THEN
        assertThat(run.getEventsSince()).isNull();
    }

    @Test
    void given_erasedContact_when_eraseContact_then_consumedEventsCleared() {
        // GIVEN
        SequenceRun run = run();
        run.consume(UUID.randomUUID());

        // WHEN
        run.eraseContact();

        // THEN
        assertThat(run.excludedEvents()).containsExactly(run.getId());
    }
}
