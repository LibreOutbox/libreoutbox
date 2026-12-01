// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.repository;

import com.libreoutbox.messaging.entity.FeedbackInboxEntry;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;

/** Feedback events waiting to be applied, across workspaces (each entry names its workspace). */
public interface FeedbackInboxRepository extends JpaRepository<FeedbackInboxEntry, UUID> {
    /** Due entries in arrival order, locked; entries locked by another worker are skipped. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(
            @QueryHint(
                    name = "jakarta.persistence.lock.timeout",
                    value = MessageRepository.SKIP_LOCKED))
    @Query(
            "select e from FeedbackInboxEntry e where e.availableAt <= :now order by e.availableAt asc")
    List<FeedbackInboxEntry> findDue(Instant now, Limit limit);
}
