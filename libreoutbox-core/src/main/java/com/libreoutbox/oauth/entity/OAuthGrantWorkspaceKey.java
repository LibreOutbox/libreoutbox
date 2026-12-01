// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

/** The key of {@link OAuthGrantWorkspace}: a grant and one of its workspaces. */
@Embeddable
public record OAuthGrantWorkspaceKey(
        @Column(name = "grant_id") UUID grantId, @Column(name = "workspace_id") UUID workspaceId)
        implements Serializable {}
