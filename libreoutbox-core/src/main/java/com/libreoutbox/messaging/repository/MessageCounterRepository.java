// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.repository;

import com.libreoutbox.messaging.entity.DailyCounterKey;
import com.libreoutbox.messaging.entity.MessageDailyCounter;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Daily message counters; every query is scoped by workspace. */
public interface MessageCounterRepository
        extends JpaRepository<MessageDailyCounter, DailyCounterKey> {
    /** Adds to every counter of one row in one statement; 0 when the row does not exist yet. */
    @Modifying(flushAutomatically = true)
    @Query(
            "update MessageDailyCounter c set c.sent = c.sent + :sent,"
                    + " c.delivered = c.delivered + :delivered, c.opened = c.opened + :opened,"
                    + " c.clicked = c.clicked + :clicked, c.bounced = c.bounced + :bounced,"
                    + " c.failed = c.failed + :failed, c.complained = c.complained + :complained,"
                    + " c.unsubscribed = c.unsubscribed + :unsubscribed"
                    + " where c.key.workspaceId = :workspaceId and c.key.day = :day")
    int increment(
            UUID workspaceId,
            LocalDate day,
            long sent,
            long delivered,
            long opened,
            long clicked,
            long bounced,
            long failed,
            long complained,
            long unsubscribed);

    /** The rows of a period (at most one per day). */
    List<MessageDailyCounter> findByKeyWorkspaceIdAndKeyDayGreaterThanEqualOrderByKeyDayAsc(
            UUID workspaceId, LocalDate from);
}
