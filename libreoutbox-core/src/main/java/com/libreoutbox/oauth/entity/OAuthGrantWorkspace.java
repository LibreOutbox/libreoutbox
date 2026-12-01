// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A workspace an OAuth grant may use. The row disappears with the grant or the workspace (database
 * cascades); every MCP tool call checks that its workspace still has a row and that the user is
 * still a member.
 */
@Getter
@Entity
@Table(name = "oauth_grant_workspaces")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OAuthGrantWorkspace {
    @EmbeddedId private OAuthGrantWorkspaceKey key;

    /** When the workspace was added to the grant. */
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public OAuthGrantWorkspace(UUID grantId, UUID workspaceId, Instant createdAt) {
        this.key = new OAuthGrantWorkspaceKey(grantId, workspaceId);
        this.createdAt = createdAt;
    }

    public UUID getGrantId() {
        return key.grantId();
    }

    public UUID getWorkspaceId() {
        return key.workspaceId();
    }
}
