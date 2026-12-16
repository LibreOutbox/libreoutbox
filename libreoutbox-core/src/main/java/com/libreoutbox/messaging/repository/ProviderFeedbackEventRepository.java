// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.repository;

import com.libreoutbox.messaging.entity.ProviderFeedbackEvent;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Stored provider feedback events; scoped by provider (which belongs to one workspace). */
public interface ProviderFeedbackEventRepository
        extends JpaRepository<ProviderFeedbackEvent, UUID> {
    /** The provider event ids among {@code eventIds} that are stored already (redeliveries). */
    @Query(
            "select e.providerEventId from ProviderFeedbackEvent e where e.workspaceId = :workspaceId and e.providerId = :providerId"
                    + " and e.providerEventId in :eventIds")
    List<String> findStoredEventIds(UUID workspaceId, UUID providerId, Collection<String> eventIds);
}
