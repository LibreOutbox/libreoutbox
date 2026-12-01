// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.entity;

import com.libreoutbox.common.entity.BaseEntity;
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
 * A refresh token of a grant. Refresh tokens rotate: each one can be used once, and using it again
 * revokes the whole grant (OAuth 2.1 section 4.3.1). Only the SHA-256 hash is stored.
 */
@Getter
@Setter
@Entity
@Table(name = "oauth_refresh_tokens")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OAuthRefreshToken extends BaseEntity {
    @Column(name = "grant_id", nullable = false, updatable = false)
    private UUID grantId;

    @Column(name = "token_hash", nullable = false, updatable = false, length = 64)
    private String tokenHash;

    /**
     * Scopes of access tokens issued with this token (a subset of the grant's), space-separated.
     */
    @Column(nullable = false, updatable = false, length = 2000)
    private String scopes;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    public OAuthRefreshToken(UUID grantId, String tokenHash, String scopes, Instant expiresAt) {
        this.grantId = grantId;
        this.tokenHash = tokenHash;
        this.scopes = scopes;
        this.expiresAt = expiresAt;
    }
}
