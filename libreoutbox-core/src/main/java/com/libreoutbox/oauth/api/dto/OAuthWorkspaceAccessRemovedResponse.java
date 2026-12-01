// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** The outcome of removing a workspace from several connections. */
public record OAuthWorkspaceAccessRemovedResponse(
        @Schema(description = "Connections that lost access to the workspace") int connections,
        @Schema(
                        description =
                                "Of those, connections that had no other workspace left and were"
                                        + " revoked")
                int revoked) {}
