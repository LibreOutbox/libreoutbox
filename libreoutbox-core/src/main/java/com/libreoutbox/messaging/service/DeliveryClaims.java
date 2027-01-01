// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.messaging.entity.DeliveryAttempt;
import com.libreoutbox.messaging.entity.DeliveryLane;
import com.libreoutbox.messaging.entity.DeliveryQueueEntry;
import com.libreoutbox.messaging.model.AttemptOutcome;
import com.libreoutbox.messaging.model.LaneBatch;
import com.libreoutbox.messaging.repository.DeliveryAttemptRepository;
import com.libreoutbox.messaging.repository.DeliveryLaneRepository;
import com.libreoutbox.messaging.repository.DeliveryQueueRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Claims batches from the delivery queue in one short transaction (no network calls):
 *
 * <ol>
 *   <li>Locks up to {@code limit} due lanes, longest waiting first, skipping lanes other workers
 *       hold ({@code SKIP LOCKED}): providers, and therefore workspaces, are served round robin, so
 *       one large campaign never starves the others.
 *   <li>Refills each lane's token bucket and claims at most as many entries as it allows (the
 *       provider's rate limit, shared by every node through the locked lane row), in priority
 *       order, again skipping locked rows. Claiming sets the lease: an entry whose worker crashes
 *       becomes claimable again when its lease ends.
 *   <li>Moves the lane to the back of the line ({@code now}), to its next entry, to its next token,
 *       or towards idle when it has nothing pending.
 * </ol>
 */
@Component
public class DeliveryClaims {
    /** Error code of attempts whose worker lease expired. */
    public static final String LEASE_EXPIRED = "LEASE_EXPIRED";

    private final DeliveryLaneRepository lanes;
    private final DeliveryQueueRepository queue;
    private final DeliveryAttemptRepository attempts;
    private final Clock clock;
    private final int batchSize;
    private final Duration lease;
    private final Duration laneRecheck;

    public DeliveryClaims(
            DeliveryLaneRepository lanes,
            DeliveryQueueRepository queue,
            DeliveryAttemptRepository attempts,
            Clock clock,
            LibreOutboxProperties properties) {
        this.lanes = lanes;
        this.queue = queue;
        this.attempts = attempts;
        this.clock = clock;
        this.batchSize = properties.delivery().batchSize();
        this.lease = properties.delivery().lease();
        this.laneRecheck = properties.delivery().laneRecheck();
    }

    /**
     * Claims one batch from each of up to {@code limit} due lanes; lanes with nothing claimable
     * yield none.
     */
    @Transactional
    public List<LaneBatch> claim(int limit) {
        Instant now = clock.instant();
        List<LaneBatch> batches = new ArrayList<>();

        for (DeliveryLane lane : lanes.findDue(now, Limit.of(limit))) {
            LaneBatch batch = claimLane(lane, now);

            if (!batch.entries().isEmpty()) {
                batches.add(batch);
            }
        }

        return batches;
    }

    private LaneBatch claimLane(DeliveryLane lane, Instant now) {
        int allowed = Math.min(batchSize, lane.refill(now));
        UUID token = UUID.randomUUID();
        List<LaneBatch.ClaimedEntry> claimed = new ArrayList<>();

        if (allowed > 0) {
            for (DeliveryQueueEntry entry :
                    queue.findClaimable(lane.getProviderId(), now, Limit.of(allowed))) {
                claimed.add(claimEntry(entry, token, now));
            }

            lane.consume(claimed.size());
        }

        reschedule(lane, now);

        return new LaneBatch(lane.getWorkspaceId(), lane.getProviderId(), token, claimed);
    }

    private LaneBatch.ClaimedEntry claimEntry(DeliveryQueueEntry entry, UUID token, Instant now) {
        int previous = entry.getAttempts();
        boolean interrupted = entry.claim(token, now.plus(lease));

        if (interrupted) {
            attempts.save(
                    new DeliveryAttempt(
                            entry.getWorkspaceId(),
                            entry.getMessageId(),
                            previous,
                            AttemptOutcome.INTERRUPTED,
                            LEASE_EXPIRED));
        }

        return new LaneBatch.ClaimedEntry(entry.getMessageId(), entry.getAttempts(), interrupted);
    }

    private void reschedule(DeliveryLane lane, Instant now) {
        queue.flush();
        Instant next = queue.findNextAvailable(lane.getProviderId()).orElse(null);

        if (next == null) {
            lane.markEmpty(now, laneRecheck);

            return;
        }

        Instant due = next.isBefore(now) ? now : next;
        Instant claimable = lane.nextClaim(now);
        lane.scheduleAt(due.isBefore(claimable) ? claimable : due);
    }
}
