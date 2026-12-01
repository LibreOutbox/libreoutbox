// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import com.libreoutbox.common.security.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

/** A workspace the user may let the client use, with the scopes their role allows there. */
public record ConsentWorkspaceResponse(
        UUID id,
        String name,
        Role role,
        @Schema(description = "Requested scopes the user's role in this workspace allows")
                List<String> grantableScopes,
        @Schema(description = "Already used by the user's existing connection to this client")
                boolean granted) {}
