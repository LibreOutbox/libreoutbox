// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.repository;

import com.libreoutbox.sequences.entity.Sequence;
import com.libreoutbox.sequences.model.SequenceStatus;
import com.libreoutbox.sequences.model.TriggerType;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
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
import org.springframework.data.jpa.repository.QueryHints;

/**
 * Sequences. Every query is scoped by workspace, except the schedule queue, which serves every
 * workspace and hands each sequence's workspace to the code that fires it.
 */
public interface SequenceRepository
        extends JpaRepository<Sequence, UUID>, JpaSpecificationExecutor<Sequence> {
    /** Lock timeout hint value for {@code SKIP LOCKED} (honoured by PostgreSQL). */
    String SKIP_LOCKED = "-2";

    Page<Sequence> findByWorkspaceId(UUID workspaceId, Pageable pageable);

    Page<Sequence> findByWorkspaceIdAndStatus(
            UUID workspaceId, SequenceStatus status, Pageable pageable);

    Optional<Sequence> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    boolean existsByWorkspaceIdAndKey(UUID workspaceId, String key);

    long countByWorkspaceIdAndStatus(UUID workspaceId, SequenceStatus status);

    /** Locks the sequence row: serializes publishing, pausing, archiving and schedule firing. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Sequence> findForUpdateByIdAndWorkspaceId(UUID id, UUID workspaceId);

    /**
     * Share-locks the sequence row: enrolments run concurrently with each other but not with a
     * change of the sequence's status or published version.
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    Optional<Sequence> findSharedByIdAndWorkspaceId(UUID id, UUID workspaceId);

    /** Ids of the sequences with the status whose published trigger is the event. */
    @Query(
            "select w.id from Sequence w where w.workspaceId = :workspaceId and w.status = :status"
                    + " and w.triggerType = :triggerType and w.triggerEvent = :event")
    List<UUID> findTriggered(
            UUID workspaceId, SequenceStatus status, TriggerType triggerType, String event);

    /** Sequences whose schedule is due, locked; rows locked by another instance are skipped. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = SKIP_LOCKED))
    @Query(
            "select w from Sequence w where w.status = :status and w.nextScheduledAt <= :now"
                    + " order by w.nextScheduledAt asc")
    List<Sequence> findDueSchedules(SequenceStatus status, Instant now, Limit limit);

    /** Archives every sequence of a workspace and stops its schedules (workspace deletion). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "update Sequence w set w.status = :archived, w.nextScheduledAt = null,"
                    + " w.scheduleCursor = null, w.version = w.version + 1"
                    + " where w.workspaceId = :workspaceId and w.status <> :archived")
    int archiveAllOfWorkspace(UUID workspaceId, SequenceStatus archived);
}
