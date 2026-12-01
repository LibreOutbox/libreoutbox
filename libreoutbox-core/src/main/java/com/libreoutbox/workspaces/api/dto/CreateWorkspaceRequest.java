// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api.dto;

import com.libreoutbox.common.validation.TimeZoneId;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Creates a workspace owned by the caller. */
public record CreateWorkspaceRequest(
        @NotBlank @Size(max = 100) String name, @TimeZoneId String timezone) {}
