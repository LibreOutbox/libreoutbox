// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.repository;

import com.libreoutbox.sequences.entity.SequenceRunWait;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Runs waiting for events; every query is scoped by workspace. */
public interface SequenceRunWaitRepository extends JpaRepository<SequenceRunWait, UUID> {
    /** The waits of a contact for an event (index {@code ix_sequence_run_waits_event}). */
    List<SequenceRunWait> findByWorkspaceIdAndContactIdAndEventName(
            UUID workspaceId, UUID contactId, String eventName);

    /** The waits of several contacts for an event (index {@code ix_sequence_run_waits_event}). */
    List<SequenceRunWait> findByWorkspaceIdAndEventNameAndContactIdIn(
            UUID workspaceId, String eventName, Collection<UUID> contactIds);

    /** Deletes the waits of a run; keeps the persistence context (the run stays managed). */
    @Modifying(flushAutomatically = true)
    @Query("delete from SequenceRunWait w where w.workspaceId = :workspaceId and w.runId = :runId")
    int deleteOfRun(UUID workspaceId, UUID runId);

    @Modifying(flushAutomatically = true)
    @Query(
            "delete from SequenceRunWait w where w.workspaceId = :workspaceId"
                    + " and w.contactId = :contactId")
    int deleteOfContact(UUID workspaceId, UUID contactId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "delete from SequenceRunWait w where w.workspaceId = :workspaceId"
                    + " and w.sequenceId = :sequenceId")
    int deleteOfSequence(UUID workspaceId, UUID sequenceId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from SequenceRunWait w where w.workspaceId = :workspaceId")
    int deleteOfWorkspace(UUID workspaceId);
}
