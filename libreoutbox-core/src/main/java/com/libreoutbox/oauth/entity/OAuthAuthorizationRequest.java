// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.entity;

import com.libreoutbox.common.entity.BaseEntity;
import com.libreoutbox.oauth.model.AuthorizationRequestStatus;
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
 * An authorization request (RFC 6749 section 4.1.1) from the moment the client redirects the user
 * until its code is redeemed. The dashboard addresses it by a random handle; only the handle's and
 * the code's SHA-256 hashes are stored.
 */
@Getter
@Setter
@Entity
@Table(name = "oauth_authorization_requests")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OAuthAuthorizationRequest extends BaseEntity {
    @Column(name = "handle_hash", nullable = false, updatable = false, length = 64)
    private String handleHash;

    /** The client_id as sent (a metadata document client may not be stored yet). */
    @Column(name = "client_identifier", nullable = false, updatable = false, length = 1000)
    private String clientIdentifier;

    @Column(name = "redirect_uri", nullable = false, updatable = false, length = 1000)
    private String redirectUri;

    @Column(updatable = false, length = 1000)
    private String state;

    @Column(name = "code_challenge", nullable = false, updatable = false, length = 128)
    private String codeChallenge;

    /** Requested supported scopes, space-separated (all supported scopes when none were named). */
    @Column(name = "requested_scopes", nullable = false, updatable = false, length = 2000)
    private String requestedScopes;

    @Column(nullable = false, updatable = false, length = 1000)
    private String resource;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AuthorizationRequestStatus status;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "user_id")
    private UUID userId;

    /** Workspaces the user chose, space-separated ids; set when approved. */
    @Column(name = "granted_workspace_ids", length = 4000)
    private String grantedWorkspaceIds;

    @Column(name = "granted_scopes", length = 2000)
    private String grantedScopes;

    @Column(name = "code_hash", length = 64)
    private String codeHash;

    @Column(name = "grant_id")
    private UUID grantId;

    public OAuthAuthorizationRequest(
            String handleHash,
            String clientIdentifier,
            String redirectUri,
            String state,
            String codeChallenge,
            String requestedScopes,
            String resource,
            Instant expiresAt) {
        this.handleHash = handleHash;
        this.clientIdentifier = clientIdentifier;
        this.redirectUri = redirectUri;
        this.state = state;
        this.codeChallenge = codeChallenge;
        this.requestedScopes = requestedScopes;
        this.resource = resource;
        this.expiresAt = expiresAt;
        this.status = AuthorizationRequestStatus.PENDING;
    }

    public boolean isPending(Instant now) {
        return status == AuthorizationRequestStatus.PENDING && now.isBefore(expiresAt);
    }
}
