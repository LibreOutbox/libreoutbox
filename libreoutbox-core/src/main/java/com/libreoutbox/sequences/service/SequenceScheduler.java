// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import com.libreoutbox.audiences.model.AudienceBatch;
import com.libreoutbox.audiences.model.AudienceSnapshot;
import com.libreoutbox.audiences.service.AudienceEvaluationService;
import com.libreoutbox.audiences.service.AudienceService;
import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.sequences.engine.ScheduleCalculator;
import com.libreoutbox.sequences.entity.Sequence;
import com.libreoutbox.sequences.entity.SequenceVersion;
import com.libreoutbox.sequences.model.SequenceStatus;
import com.libreoutbox.sequences.model.TriggerDefinition;
import com.libreoutbox.sequences.model.TriggerType;
import com.libreoutbox.sequences.repository.SequenceRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fires {@code SCHEDULE} triggers. Each call claims one due sequence (rows locked by other
 * instances are skipped) and enrols the next batch of eligible contacts of its audience, or of the
 * whole workspace when it has none, under the sequence's lock. A fire spanning several batches
 * remembers its scan position and stays due as of now, so other due sequences (ordered by due time)
 * take their turn before its next batch; when the scan is complete the next fire time is computed
 * from now in the trigger's time zone (missed fires are skipped, not repeated).
 */
@Slf4j
@Component
public class SequenceScheduler {
    private final SequenceRepository sequences;
    private final SequenceEnrolment enrolment;
    private final AudienceService audiences;
    private final AudienceEvaluationService evaluation;
    private final Clock clock;
    private final int batchSize;

    public SequenceScheduler(
            SequenceRepository sequences,
            SequenceEnrolment enrolment,
            AudienceService audiences,
            AudienceEvaluationService evaluation,
            Clock clock,
            LibreOutboxProperties properties) {
        this.sequences = sequences;
        this.enrolment = enrolment;
        this.audiences = audiences;
        this.evaluation = evaluation;
        this.clock = clock;
        this.batchSize = properties.sequences().batchSize();
    }

    /**
     * Fires one batch of one due sequence.
     *
     * @return whether a due sequence was found
     */
    @Transactional
    public boolean fireNext() {
        Instant now = clock.instant();
        List<Sequence> due = sequences.findDueSchedules(SequenceStatus.ACTIVE, now, Limit.of(1));

        if (due.isEmpty()) {
            return false;
        }

        fire(due.getFirst(), now);

        return true;
    }

    private void fire(Sequence sequence, Instant now) {
        SequenceVersion version = enrolment.publishedVersion(sequence);
        TriggerDefinition trigger = version.getDefinition().trigger();

        if (trigger.type() != TriggerType.SCHEDULE) {
            sequence.schedule(null);

            return;
        }

        Optional<Map<String, Object>> definition = audienceDefinition(sequence, trigger);

        if (definition.isEmpty()) {
            log.warn("Sequence {} skipped a fire: its audience is unavailable", sequence.getId());
            sequence.schedule(next(trigger, now));

            return;
        }

        AudienceBatch batch =
                evaluation.eligibleAfter(
                        sequence.getWorkspaceId(),
                        definition.get(),
                        sequence.getScheduleCursor(),
                        batchSize);

        for (ContactSnapshot contact : batch.contacts()) {
            enrolment.enrolLocked(version, contact.id(), Map.of(), null, Map.of());
        }

        if (batch.done()) {
            sequence.schedule(next(trigger, now));
        } else {
            sequence.continueSchedule(batch.cursor(), now);
        }
    }

    private Optional<Map<String, Object>> audienceDefinition(
            Sequence sequence, TriggerDefinition trigger) {
        if (trigger.audienceId() == null) {
            return Optional.of(Map.of());
        }

        return audiences
                .find(sequence.getWorkspaceId(), trigger.audienceId())
                .filter(audience -> audience.archivedAt() == null)
                .map(AudienceSnapshot::definition);
    }

    private static Instant next(TriggerDefinition trigger, Instant now) {
        return ScheduleCalculator.next(trigger.cron(), trigger.timezone(), now).orElse(null);
    }
}
