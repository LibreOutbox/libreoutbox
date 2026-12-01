// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.security;

import java.util.Optional;
import java.util.UUID;

/** Resolves a user's role in a workspace. Implemented by the workspaces feature. */
public interface WorkspaceRoleLookup {
    Optional<Role> roleOf(UUID userId, UUID workspaceId);
}
