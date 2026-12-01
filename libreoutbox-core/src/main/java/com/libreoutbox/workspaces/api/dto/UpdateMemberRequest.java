// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api.dto;

import com.libreoutbox.common.security.Role;
import jakarta.validation.constraints.NotNull;

/** Changes a member's role. */
public record UpdateMemberRequest(@NotNull Role role) {}
