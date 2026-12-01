// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.engine;

/**
 * Marks a bean whose {@code @McpTool} methods are MCP tools. Every workspace-scoped tool method
 * takes a required {@code workspaceId} parameter (validated against the caller's grant and
 * membership before the call), declares its permission with
 * {@code @PreAuthorize("@authz.can('...')")}, exactly like the REST endpoint for the same
 * operation, and acts only in that workspace.
 */
public interface McpToolSet {}
