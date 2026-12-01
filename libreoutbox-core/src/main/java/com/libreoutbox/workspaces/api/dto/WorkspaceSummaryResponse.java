// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api.dto;

import com.libreoutbox.common.security.Role;
import java.util.UUID;

/** A workspace in the caller's workspace list. */
public record WorkspaceSummaryResponse(UUID id, String name, String slug, Role role) {}
