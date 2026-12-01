// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events.repository;

import com.libreoutbox.events.entity.IncomingEvent;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Stored events. Every lookup is scoped to a workspace. */
public interface IncomingEventRepository
        extends JpaRepository<IncomingEvent, UUID>, JpaSpecificationExecutor<IncomingEvent> {
    Optional<IncomingEvent> findByWorkspaceIdAndEventId(UUID workspaceId, String eventId);

    /** Erases the events of a contact in one statement (GDPR erasure). */
    @Modifying
    @Query(
            "delete from IncomingEvent e"
                    + " where e.workspaceId = :workspaceId and e.contactId = :contactId")
    int deleteByContact(@Param("workspaceId") UUID workspaceId, @Param("contactId") UUID contactId);
}
