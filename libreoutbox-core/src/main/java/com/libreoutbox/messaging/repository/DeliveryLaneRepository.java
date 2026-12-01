// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.repository;

import com.libreoutbox.messaging.entity.DeliveryLane;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;

/** Delivery lanes (one per provider with pending work), claimed across workspaces. */
public interface DeliveryLaneRepository extends JpaRepository<DeliveryLane, UUID> {
    /** Lanes with due work, longest waiting first, locked; locked lanes are skipped. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(
            @QueryHint(
                    name = "jakarta.persistence.lock.timeout",
                    value = MessageRepository.SKIP_LOCKED))
    @Query("select l from DeliveryLane l where l.nextDueAt <= :now order by l.nextDueAt asc")
    List<DeliveryLane> findDue(Instant now, Limit limit);

    /**
     * Makes the lane due at {@code at} unless it already is earlier. Lanes that are already due are
     * not written (and not locked), so busy lanes cost enqueueing nothing.
     */
    @Modifying
    @Query(
            "update DeliveryLane l set l.nextDueAt = :at, l.emptySince = null"
                    + " where l.providerId = :providerId"
                    + " and (l.nextDueAt is null or l.nextDueAt > :at)")
    int wake(UUID providerId, Instant at);

    /** Applies a changed provider rate limit; lanes with the same rate are not written. */
    @Modifying
    @Query(
            "update DeliveryLane l set l.ratePerSecond = :rate"
                    + " where l.providerId = :providerId and l.ratePerSecond <> :rate")
    int changeRate(UUID providerId, int rate);
}
