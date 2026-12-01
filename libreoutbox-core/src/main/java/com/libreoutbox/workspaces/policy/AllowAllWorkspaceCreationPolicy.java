// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.policy;

import com.libreoutbox.spi.workspaces.WorkspaceCreationPolicy;
import java.util.UUID;

/**
 * Open-source default: anyone signed in may create workspaces; the creator is the billing
 * reference.
 */
public class AllowAllWorkspaceCreationPolicy implements WorkspaceCreationPolicy {
    @Override
    public Decision evaluate(UUID userId, long ownedWorkspaces) {
        return Decision.allow(userId.toString());
    }
}
