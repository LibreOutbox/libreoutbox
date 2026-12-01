// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api.dto;

import com.libreoutbox.common.security.Role;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A workspace and the caller's role in it. */
public record WorkspaceResponse(
        UUID id,
        String name,
        String slug,
        String timezone,
        @Nullable Role role,
        TrackingSettingsResponse tracking,
        EmailLinksResponse links,
        EmailLinkDefaultsResponse linkDefaults,
        Instant createdAt) {}
