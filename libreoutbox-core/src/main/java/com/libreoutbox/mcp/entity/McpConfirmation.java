// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A prepared sending operation awaiting the user's explicit approval: a {@code prepare_*} tool
 * stores what the user was shown, and the matching {@code confirm_*} tool only proceeds with the
 * one-time token while nothing changed. Stored in the database so any API node can confirm.
 */
@Getter
@Setter
@Entity
@Table(name = "mcp_confirmations")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class McpConfirmation extends WorkspaceScopedEntity {
    @Column(name = "token_hash", nullable = false, updatable = false, length = 64)
    private String tokenHash;

    @Column(nullable = false, updatable = false, length = 50)
    private String action;

    @Column(name = "target_id", nullable = false, updatable = false)
    private UUID targetId;

    /** The target's last modification when the summary was prepared. */
    @Column(name = "target_updated_at", nullable = false, updatable = false)
    private Instant targetUpdatedAt;

    /** The OAuth grant that prepared it; only the same client may confirm. */
    @Column(name = "credential_id", updatable = false)
    private UUID credentialId;

    @Column(name = "expected_count", nullable = false, updatable = false)
    private long expectedCount;

    @Column(name = "scheduled_at", updatable = false)
    private Instant scheduledAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    public McpConfirmation(
            UUID workspaceId,
            String tokenHash,
            String action,
            UUID targetId,
            Instant targetUpdatedAt,
            UUID credentialId,
            long expectedCount,
            Instant scheduledAt,
            Instant expiresAt) {
        super(workspaceId);
        this.tokenHash = tokenHash;
        this.action = action;
        this.targetId = targetId;
        this.targetUpdatedAt = targetUpdatedAt;
        this.credentialId = credentialId;
        this.expectedCount = expectedCount;
        this.scheduledAt = scheduledAt;
        this.expiresAt = expiresAt;
    }
}
