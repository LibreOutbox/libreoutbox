// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.repository;

import com.libreoutbox.messaging.entity.DeliveryAttempt;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Delivery attempts. Every lookup is scoped to a workspace. */
public interface DeliveryAttemptRepository extends JpaRepository<DeliveryAttempt, UUID> {
    List<DeliveryAttempt> findByWorkspaceIdAndMessageIdOrderByAttemptNumberAsc(
            UUID workspaceId, UUID messageId);
}
