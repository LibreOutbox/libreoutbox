// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.contacts.api.dto.CreateContactRequest;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.sequences.model.RunStatus;
import com.libreoutbox.sequences.model.RunStatusCount;
import com.libreoutbox.sequences.repository.SequenceRunRepository;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.TestDatabase;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.flowable.engine.ManagementService;
import org.flowable.engine.ProcessEngineConfiguration;
import org.flowable.job.service.impl.asyncexecutor.AsyncExecutor;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Enrols a whole workspace through a schedule and lets the real job executor (8 threads) run the
 * first steps, measuring both phases. The volume defaults to 400 contacts (four enrolment batches)
 * so the suite stays fast; set {@code -Dlibreoutbox.test.enrolment-volume=100000} to measure more.
 */
class SequenceEnrolmentVolumeIntegrationTest extends SequenceTestBase {
    private static final Logger log =
            LoggerFactory.getLogger(SequenceEnrolmentVolumeIntegrationTest.class);

    private static final int VOLUME = Integer.getInteger("libreoutbox.test.enrolment-volume", 400);
    private static final Duration MAX_PROCESSING = Duration.ofMinutes(10);

    @Autowired private ContactService contacts;
    @Autowired private SequenceRunRepository runs;
    @Autowired private ManagementService management;
    @Autowired private ProcessEngineConfiguration engineConfiguration;

    @Test
    void given_scheduleForWholeWorkspace_when_fired_then_everyContactEnrolledInBatches()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID workspaceId = owner.workspaceId();

        for (int index = 0; index < VOLUME; index++) {
            contacts.create(
                    workspaceId,
                    new CreateContactRequest(
                            "contact" + index + "@example.com",
                            null,
                            true,
                            Map.of("plan", index % 2 == 0 ? "pro" : "free")));
        }

        UUID sequenceId =
                activeSequence(
                        owner,
                        "digest",
                        definition(
                                Map.of(
                                        "type", "SCHEDULE",
                                        "cron", "0 0 * * * *",
                                        "timezone", "UTC"),
                                "ONCE",
                                steps(
                                        "check",
                                        Map.of(
                                                "type", "CONDITION",
                                                "condition",
                                                        Map.of(
                                                                "path", "contact.attributes.plan",
                                                                "op", "eq",
                                                                "value", "pro"),
                                                "yes", "wait",
                                                "no", "done"),
                                        "wait",
                                        Map.of("type", "DELAY", "duration", "P1D"),
                                        "done",
                                        Map.of("type", "EXIT", "reason", "free"))));
        clock.advance(Duration.ofMinutes(61));

        // WHEN
        long enrolStart = System.nanoTime();
        int fires = 0;

        while (enrolled(workspaceId, sequenceId) < VOLUME && fires < 100) {
            schedules.fireDue();
            fires++;
        }

        Duration enrolment = Duration.ofNanos(System.nanoTime() - enrolStart);
        long processStart = System.nanoTime();
        AsyncExecutor executor = engineConfiguration.getAsyncExecutor();
        executor.start();

        try {
            while (management.createJobQuery().count() > 0
                    && Duration.ofNanos(System.nanoTime() - processStart).compareTo(MAX_PROCESSING)
                            < 0) {
                Thread.sleep(100);
            }
        } finally {
            executor.shutdown();
        }

        Duration processing = Duration.ofNanos(System.nanoTime() - processStart);

        // THEN
        Map<RunStatus, Long> byStatus = byStatus(workspaceId, sequenceId);
        assertThat(byStatus.getOrDefault(RunStatus.ACTIVE, 0L)).isEqualTo(VOLUME / 2);
        assertThat(byStatus.getOrDefault(RunStatus.EXITED, 0L)).isEqualTo(VOLUME - VOLUME / 2);
        log.info(
                "Sequence enrolment volume ({}): {} contacts enrolled in {} ms ({} schedule job"
                        + " runs), first steps executed in {} ms ({} runs/s)",
                TestDatabase.isPostgres() ? "PostgreSQL" : "H2",
                VOLUME,
                enrolment.toMillis(),
                fires,
                processing.toMillis(),
                Math.round(VOLUME * 1000.0 / Math.max(1, processing.toMillis())));
    }

    private long enrolled(UUID workspaceId, UUID sequenceId) {
        return byStatus(workspaceId, sequenceId).values().stream().mapToLong(Long::longValue).sum();
    }

    private Map<RunStatus, Long> byStatus(UUID workspaceId, UUID sequenceId) {
        return runs.countByStatus(workspaceId, sequenceId).stream()
                .collect(Collectors.toMap(RunStatusCount::status, RunStatusCount::count));
    }
}
