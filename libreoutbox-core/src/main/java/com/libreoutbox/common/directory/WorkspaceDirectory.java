// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.directory;

import com.libreoutbox.common.links.EmailLinkTemplates;
import java.util.Optional;
import java.util.UUID;

/** Read access to workspace settings for features that act on behalf of a workspace. */
public interface WorkspaceDirectory {
    Optional<WorkspaceInfo> find(UUID workspaceId);

    /** Whether the workspace exists and is not deleted. */
    boolean isActive(UUID workspaceId);

    /** Settings of an active (not deleted) workspace. */
    record WorkspaceInfo(
            UUID id,
            String name,
            String timezone,
            String billingRef,
            WorkspaceTracking tracking,
            EmailLinkTemplates links) {}
}
