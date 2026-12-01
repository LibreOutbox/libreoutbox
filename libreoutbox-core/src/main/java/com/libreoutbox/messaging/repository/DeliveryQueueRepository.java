// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.repository;

import com.libreoutbox.messaging.entity.DeliveryQueueEntry;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;

/**
 * Pending deliveries. The claim queries serve every workspace of a lane's provider (a lane belongs
 * to one workspace) and hand the workspace to the code that processes the entries.
 */
public interface DeliveryQueueRepository extends JpaRepository<DeliveryQueueEntry, UUID> {
    /**
     * Claimable entries of a lane in priority order, locked; rows locked by another worker are
     * skipped, so several workers claim concurrently without blocking each other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(
            @QueryHint(
                    name = "jakarta.persistence.lock.timeout",
                    value = MessageRepository.SKIP_LOCKED))
    @Query(
            "select e from DeliveryQueueEntry e where e.laneId = :laneId and e.availableAt <= :now"
                    + " order by e.priority asc, e.availableAt asc")
    List<DeliveryQueueEntry> findClaimable(UUID laneId, Instant now, Limit limit);

    /** When the lane's next entry becomes available (claimed entries: their lease end). */
    @Query("select min(e.availableAt) from DeliveryQueueEntry e where e.laneId = :laneId")
    Optional<Instant> findNextAvailable(UUID laneId);

    /** The entries of a batch still claimed with the token, locked in a stable order. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select e from DeliveryQueueEntry e where e.messageId in :ids and e.claimToken = :token"
                    + " order by e.messageId")
    List<DeliveryQueueEntry> findClaimed(Collection<UUID> ids, UUID token);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<DeliveryQueueEntry> findLockedByMessageIdAndWorkspaceId(
            UUID messageId, UUID workspaceId);

    @Modifying
    @Query("delete from DeliveryQueueEntry e where e.messageId in :ids")
    int deleteByMessageIds(Collection<UUID> ids);

    /** Removes a campaign's unclaimed entries; claimed ones finish normally. */
    @Modifying
    @Query(
            "delete from DeliveryQueueEntry e where e.workspaceId = :workspaceId"
                    + " and e.claimToken is null and e.messageId in (select m.id from Message m"
                    + " where m.workspaceId = :workspaceId and m.campaignId = :campaignId)")
    int deleteUnclaimedForCampaign(UUID workspaceId, UUID campaignId);

    /** Removes an erased contact's unclaimed entries. */
    @Modifying
    @Query(
            "delete from DeliveryQueueEntry e where e.workspaceId = :workspaceId"
                    + " and e.claimToken is null and e.messageId in (select m.id from Message m"
                    + " where m.workspaceId = :workspaceId and m.contactId = :contactId)")
    int deleteUnclaimedForContact(UUID workspaceId, UUID contactId);

    /** Entries due now and not held by a worker (queue depth). */
    long countByAvailableAtLessThanEqualAndClaimTokenIsNull(Instant now);

    /** The due time of the oldest unclaimed entry. */
    @Query("select min(e.availableAt) from DeliveryQueueEntry e where e.claimToken is null")
    Optional<Instant> findOldestUnclaimed();
}
