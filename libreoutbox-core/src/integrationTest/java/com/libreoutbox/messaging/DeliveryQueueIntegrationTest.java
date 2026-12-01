// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.libreoutbox.messaging.model.LaneBatch;
import com.libreoutbox.messaging.service.DeliveryBatchProcessor;
import com.libreoutbox.messaging.service.DeliveryClaims;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.TestDatabase;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Claims of the delivery queue: concurrency across workers, lease expiry and fairness. */
class DeliveryQueueIntegrationTest extends MessagingTestBase {
    @Autowired private DeliveryClaims claims;
    @Autowired private DeliveryBatchProcessor processor;

    @Test
    void given_severalWorkersClaimingConcurrently_when_claim_then_everyMessageIsClaimedOnce()
            throws Exception {
        // GIVEN
        assumeTrue(TestDatabase.isPostgres(), "SKIP LOCKED needs PostgreSQL");
        Api.Session owner = api.setup("owner@example.com");
        consoleProvider(owner);
        welcomeTemplate(owner);
        Set<UUID> sent = new HashSet<>();

        for (int index = 0; index < 60; index++) {
            sent.add(sendOk(owner, "welcome", "user" + index + "@example.com"));
        }

        List<UUID> claimed = Collections.synchronizedList(new ArrayList<>());
        List<Callable<Void>> workers = new ArrayList<>();

        for (int worker = 0; worker < 4; worker++) {
            workers.add(() -> {
                for (int round = 0; round < 40; round++) {
                    claims.claim(4)
                            .forEach(batch ->
                                    batch.entries()
                                            .forEach(entry -> claimed.add(entry.messageId())));
                }

                return null;
            });
        }

        // WHEN
        try (ExecutorService executor = Executors.newFixedThreadPool(4)) {
            for (Future<Void> result : executor.invokeAll(workers)) {
                result.get();
            }
        }

        // THEN
        assertThat(claimed).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(sent);
    }

    @Test
    void given_expiredLease_when_claimAgain_then_messageIsReclaimedAndTheStaleOutcomeIgnored()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        consoleProvider(owner);
        welcomeTemplate(owner);
        UUID id = sendOk(owner, "welcome", "ada@example.com");
        LaneBatch crashed = claims.claim(1).getFirst();
        expireLeases();

        // WHEN
        LaneBatch recovered = claims.claim(1).getFirst();
        processor.process(crashed, () -> false);
        String afterStaleOutcome = statusOf(owner, id);
        processor.process(recovered, () -> false);

        // THEN
        assertThat(recovered.entries())
                .singleElement()
                .satisfies(entry -> {
                    assertThat(entry.messageId()).isEqualTo(id);
                    assertThat(entry.interrupted()).isTrue();
                    assertThat(entry.attempts()).isEqualTo(2);
                });
        assertThat(afterStaleOutcome).isEqualTo("QUEUED");
        assertThat(statusOf(owner, id)).isEqualTo("SENT");
        assertThat(eventTypes(owner, id)).containsExactly("QUEUED", "SENT");
    }

    @Test
    void given_largeAndSmallWorkspace_when_claimOneLaneAtATime_then_bothAreServedInTurn()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        consoleProvider(owner);
        welcomeTemplate(owner);

        for (int index = 0; index < 30; index++) {
            sendOk(owner, "welcome", "bulk" + index + "@example.com");
        }

        Api.Session other = owner.inWorkspace(secondWorkspace(owner));
        consoleProvider(other);
        welcomeTemplate(other);
        UUID small = sendOk(other, "welcome", "ada@example.com");

        // WHEN
        LaneBatch first = claims.claim(1).getFirst();
        LaneBatch second = claims.claim(1).getFirst();

        // THEN
        assertThat(first.workspaceId()).isEqualTo(owner.workspaceId());
        assertThat(first.entries()).hasSize(30);
        assertThat(second.workspaceId()).isEqualTo(other.workspaceId());
        assertThat(second.entries())
                .extracting(LaneBatch.ClaimedEntry::messageId)
                .containsExactly(small);
    }

    @Test
    void given_stoppingWorker_when_processBatch_then_messagesAreReleasedWithoutAnAttempt()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        consoleProvider(owner);
        welcomeTemplate(owner);
        UUID id = sendOk(owner, "welcome", "ada@example.com");
        LaneBatch batch = claims.claim(1).getFirst();

        // WHEN
        processor.process(batch, () -> true);

        // THEN
        assertThat(statusOf(owner, id)).isEqualTo("QUEUED");
        assertThat(
                        jdbc.queryForObject(
                                "select attempts from libreoutbox.delivery_queue where message_id = ?",
                                Integer.class,
                                id))
                .isZero();
        deliverAll();
        assertThat(statusOf(owner, id)).isEqualTo("SENT");
    }

    @Test
    void given_messageEnqueuedUnseenDuringClaim_when_batchRecorded_then_laneDueAgainNow()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        consoleProvider(owner);
        welcomeTemplate(owner);
        sendOk(owner, "welcome", "ada@example.com");
        LaneBatch batch = claims.claim(1).getFirst();
        UUID late = sendOk(owner, "welcome", "bob@example.com");
        Timestamp leaseEnd = Timestamp.from(Instant.now().plusSeconds(300));
        jdbc.update("update libreoutbox.delivery_lanes set next_due_at = ?", leaseEnd);

        // WHEN
        processor.process(batch, () -> false);
        List<LaneBatch> next = claims.claim(1);

        // THEN
        assertThat(next)
                .singleElement()
                .satisfies(lane ->
                        assertThat(lane.entries())
                                .extracting(LaneBatch.ClaimedEntry::messageId)
                                .containsExactly(late));
    }

    private void expireLeases() {
        Timestamp past = Timestamp.from(Instant.now().minusSeconds(1));
        jdbc.update("update libreoutbox.delivery_queue set available_at = ?", past);
        jdbc.update("update libreoutbox.delivery_lanes set next_due_at = ?", past);
    }
}
