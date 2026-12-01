// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.engine;

/** Shared descriptions of tool parameters. */
public final class McpToolParams {
    /** The required first argument of every workspace-scoped tool. */
    public static final String WORKSPACE_ID =
            "The workspace to act in: the id of a workspace from list_workspaces";

    public static final String PAGE = "Zero-based page; default 0";

    public static final String SIZE = "Page size 1-100; default 20";

    public static final String CURSOR =
            "page.nextCursor of the previous result for the next page; omit for the first page";

    private McpToolParams() {}
}
