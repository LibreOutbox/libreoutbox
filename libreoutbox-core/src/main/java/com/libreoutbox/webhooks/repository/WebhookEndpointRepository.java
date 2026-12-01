// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.repository;

import com.libreoutbox.webhooks.entity.WebhookEndpoint;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** Webhook endpoints; every query is scoped by workspace. */
public interface WebhookEndpointRepository
        extends JpaRepository<WebhookEndpoint, UUID>, JpaSpecificationExecutor<WebhookEndpoint> {
    Page<WebhookEndpoint> findByWorkspaceId(UUID workspaceId, Pageable pageable);

    Optional<WebhookEndpoint> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    Optional<WebhookEndpoint> findByWorkspaceIdAndKey(UUID workspaceId, String key);

    boolean existsByWorkspaceIdAndKey(UUID workspaceId, String key);
}
