// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.repository;

import com.libreoutbox.sequences.entity.SequenceRun;
import com.libreoutbox.sequences.model.RunActivity;
import com.libreoutbox.sequences.model.RunStatus;
import com.libreoutbox.sequences.model.RunStatusCount;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * Sequence runs (the read model of the engine's process instances); every query is scoped by
 * workspace.
 */
public interface SequenceRunRepository
        extends JpaRepository<SequenceRun, UUID>, JpaSpecificationExecutor<SequenceRun> {
    Optional<SequenceRun> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<SequenceRun> findLockedByIdAndWorkspaceId(UUID id, UUID workspaceId);

    Page<SequenceRun> findByWorkspaceIdAndSequenceId(
            UUID workspaceId, UUID sequenceId, Pageable pageable);

    Page<SequenceRun> findByWorkspaceIdAndSequenceIdAndStatus(
            UUID workspaceId, UUID sequenceId, RunStatus status, Pageable pageable);

    boolean existsByWorkspaceIdAndSequenceIdAndContactId(
            UUID workspaceId, UUID sequenceId, UUID contactId);

    boolean existsByWorkspaceIdAndSequenceIdAndContactIdAndStatusIn(
            UUID workspaceId, UUID sequenceId, UUID contactId, Collection<RunStatus> statuses);

    long countByWorkspaceIdAndContactId(UUID workspaceId, UUID contactId);

    /** Ends the open runs of a sequence. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "update SequenceRun r set r.status = :status, r.exitReason = :reason, r.endedAt = :now,"
                    + " r.wakeAt = null, r.waitingEvent = null, r.version = r.version + 1"
                    + " where r.workspaceId = :workspaceId and r.sequenceId = :sequenceId"
                    + " and r.status in :open")
    int endOpenOfSequence(
            UUID workspaceId,
            UUID sequenceId,
            Collection<RunStatus> open,
            RunStatus status,
            String reason,
            Instant now);

    /** Ends the open runs of a workspace. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "update SequenceRun r set r.status = :status, r.exitReason = :reason, r.endedAt = :now,"
                    + " r.wakeAt = null, r.waitingEvent = null, r.version = r.version + 1"
                    + " where r.workspaceId = :workspaceId and r.status in :open")
    int endOpenOfWorkspace(
            UUID workspaceId,
            Collection<RunStatus> open,
            RunStatus status,
            String reason,
            Instant now);

    List<SequenceRun> findByWorkspaceIdAndContactId(UUID workspaceId, UUID contactId);

    @Query(
            "select new com.libreoutbox.sequences.model.RunStatusCount(r.status, count(r))"
                    + " from SequenceRun r where r.workspaceId = :workspaceId"
                    + " and r.sequenceId = :sequenceId group by r.status")
    List<RunStatusCount> countByStatus(UUID workspaceId, UUID sequenceId);

    /** The newest runs of a contact with their sequence's key and name. */
    @Query(
            "select new com.libreoutbox.sequences.model.RunActivity(r.id, r.sequenceId, w.key,"
                    + " w.name, r.status, r.currentStep, r.startedAt, r.endedAt, r.exitReason)"
                    + " from SequenceRun r join Sequence w on w.id = r.sequenceId"
                    + " where r.workspaceId = :workspaceId and w.workspaceId = :workspaceId"
                    + " and r.contactId = :contactId order by r.startedAt desc, r.id desc")
    List<RunActivity> recentOfContact(UUID workspaceId, UUID contactId, Limit limit);

    /** The newest runs of a contact older than {@code (at, id)} (keyset paging). */
    @Query(
            "select new com.libreoutbox.sequences.model.RunActivity(r.id, r.sequenceId, w.key,"
                    + " w.name, r.status, r.currentStep, r.startedAt, r.endedAt, r.exitReason)"
                    + " from SequenceRun r join Sequence w on w.id = r.sequenceId"
                    + " where r.workspaceId = :workspaceId and w.workspaceId = :workspaceId"
                    + " and r.contactId = :contactId"
                    + " and (r.startedAt < :at or (r.startedAt = :at and r.id < :id))"
                    + " order by r.startedAt desc, r.id desc")
    List<RunActivity> recentOfContactBefore(
            UUID workspaceId, UUID contactId, Instant at, UUID id, Limit limit);
}
