// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.apikeys.entity;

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

/** A workspace API key. Only the SHA-256 hash of the secret and a display prefix are stored. */
@Getter
@Setter
@Entity
@Table(name = "api_keys")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ApiKey extends WorkspaceScopedEntity {
    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, updatable = false, length = 16)
    private String prefix;

    @Column(name = "key_hash", nullable = false, updatable = false, length = 64)
    private String keyHash;

    /** Space-separated permission values. */
    @Column(nullable = false, length = 2000)
    private String scopes;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    public ApiKey(
            UUID workspaceId,
            String name,
            String prefix,
            String keyHash,
            String scopes,
            UUID createdBy,
            Instant expiresAt) {
        super(workspaceId);
        this.name = name;
        this.prefix = prefix;
        this.keyHash = keyHash;
        this.scopes = scopes;
        this.createdBy = createdBy;
        this.expiresAt = expiresAt;
    }

    public boolean isUsable(Instant now) {
        return revokedAt == null && (expiresAt == null || now.isBefore(expiresAt));
    }
}
