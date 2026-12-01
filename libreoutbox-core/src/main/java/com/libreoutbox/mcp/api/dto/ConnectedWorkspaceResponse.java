// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api.dto;

import com.libreoutbox.common.security.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

/**
 * A workspace an MCP connection may use.
 *
 * @param id the workspaceId to pass to other tools
 * @param name the workspace's name
 * @param role the user's current role there
 * @param permissions what the connection may do there: the granted scopes within the role
 */
public record ConnectedWorkspaceResponse(
        UUID id,
        String name,
        Role role,
        @Schema(example = "[\"contacts:read\", \"templates:write\"]") List<String> permissions) {}
