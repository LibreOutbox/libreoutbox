// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.entity;

import com.libreoutbox.common.entity.BaseEntity;
import com.libreoutbox.oauth.model.GrantRevocationReason;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A connection: what a user allowed one client to do, in the workspaces listed in {@link
 * OAuthGrantWorkspace}. A user has at most one active grant per client; consenting again updates
 * it. Tokens carry the grant id only; every request re-checks that the grant is active and every
 * tool call that its workspace is still granted and the user still a member, and intersects the
 * scopes with the user's current role there, so revoking the grant, removing a workspace from it,
 * removing the member or lowering the role takes effect immediately.
 */
@Getter
@Setter
@Entity
@Table(name = "oauth_grants")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OAuthGrant extends BaseEntity {
    @Column(name = "client_id", nullable = false, updatable = false)
    private UUID clientId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    /** Granted scopes, space-separated; replaced when the user consents again. */
    @Column(nullable = false, length = 2000)
    private String scopes;

    @Column(nullable = false, updatable = false, length = 1000)
    private String resource;

    /** Extended on every refresh; the grant ends when no refresh happened for that long. */
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "revoked_reason", length = 30)
    private GrantRevocationReason revokedReason;

    public OAuthGrant(
            UUID clientId, UUID userId, String scopes, String resource, Instant expiresAt) {
        this.clientId = clientId;
        this.userId = userId;
        this.scopes = scopes;
        this.resource = resource;
        this.expiresAt = expiresAt;
    }

    public boolean isActive(Instant now) {
        return revokedAt == null && now.isBefore(expiresAt);
    }

    public void revoke(Instant now, GrantRevocationReason reason) {
        if (revokedAt == null) {
            revokedAt = now;
            revokedReason = reason;
        }
    }
}
