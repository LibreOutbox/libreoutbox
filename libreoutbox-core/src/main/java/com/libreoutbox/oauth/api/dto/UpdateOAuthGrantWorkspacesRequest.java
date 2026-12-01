// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** The complete new set of workspaces of one of the user's connections. */
public record UpdateOAuthGrantWorkspacesRequest(
        @Schema(
                        description =
                                "Workspaces the connection may use from now on; each must be one"
                                        + " the user belongs to. Revoke the connection to remove"
                                        + " all of them")
                @NotNull
                @Size(min = 1, max = 100)
                List<@NotNull UUID> workspaceIds) {}
