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

/**
 * An access token of a grant: an opaque random value of which only the SHA-256 hash is stored, like
 * refresh tokens and API keys. Only LibreOutbox verifies its own access tokens, so they need no
 * signature (and no quantum-vulnerable public-key cryptography).
 */
@Getter
@Entity
@Table(name = "oauth_access_tokens")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OAuthAccessToken extends BaseEntity {
    @Column(name = "grant_id", nullable = false, updatable = false)
    private UUID grantId;

    @Column(name = "token_hash", nullable = false, updatable = false, length = 64)
    private String tokenHash;

    /** The protected resource (audience, RFC 8707) the token was issued for. */
    @Column(nullable = false, updatable = false, length = 1000)
    private String resource;

    /** Granted scopes (a subset of the grant's), space-separated. */
    @Column(nullable = false, updatable = false, length = 2000)
    private String scopes;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    public OAuthAccessToken(
            UUID grantId, String tokenHash, String resource, String scopes, Instant expiresAt) {
        this.grantId = grantId;
        this.tokenHash = tokenHash;
        this.resource = resource;
        this.scopes = scopes;
        this.expiresAt = expiresAt;
    }
}
