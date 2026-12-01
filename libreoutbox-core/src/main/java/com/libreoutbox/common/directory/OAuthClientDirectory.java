// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.directory;

import java.util.Optional;
import java.util.UUID;

/**
 * The client application behind an OAuth grant, for features that display who acted (audit). The
 * OAuth feature implements it; without an implementation, MCP actions are shown without the client
 * name.
 */
public interface OAuthClientDirectory {
    /** The display name of the client the grant was issued to, in the workspace. */
    Optional<String> clientName(UUID workspaceId, UUID grantId);
}
