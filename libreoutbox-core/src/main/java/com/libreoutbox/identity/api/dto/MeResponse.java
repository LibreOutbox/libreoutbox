// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.api.dto;

import com.libreoutbox.workspaces.api.dto.WorkspaceSummaryResponse;
import java.util.List;

/** The signed-in user and the workspaces they belong to. */
public record MeResponse(UserResponse user, List<WorkspaceSummaryResponse> workspaces) {}
