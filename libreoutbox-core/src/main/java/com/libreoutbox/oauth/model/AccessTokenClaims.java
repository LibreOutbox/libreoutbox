// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.model;

import com.libreoutbox.common.security.Permission;
import java.util.Set;
import java.util.UUID;

/**
 * What a valid access token names. Tokens name no workspace and no user: the grant's user and
 * workspaces are read from the database on every request, so removing one takes effect before the
 * token expires.
 *
 * @param grantId the grant the token belongs to
 * @param scopes the scopes the token was issued with
 */
public record AccessTokenClaims(UUID grantId, Set<Permission> scopes) {}
