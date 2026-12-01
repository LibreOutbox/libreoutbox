// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api.dto;

import com.libreoutbox.common.security.PrincipalType;
import com.libreoutbox.workspaces.api.dto.WorkspaceResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * A workspace an MCP connection uses and what it may do there.
 *
 * @param workspace the workspace
 * @param principalType always {@code OAUTH_CLIENT}: MCP clients authorize through OAuth
 * @param permissions the permissions this client holds now (scopes within the user's role)
 */
public record WorkspaceContextResponse(
        WorkspaceResponse workspace,
        PrincipalType principalType,
        @Schema(example = "[\"contacts:read\"]") List<String> permissions) {}
