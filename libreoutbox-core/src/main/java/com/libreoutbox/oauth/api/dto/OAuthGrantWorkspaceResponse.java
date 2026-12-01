// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/** A workspace a connection may use. */
public record OAuthGrantWorkspaceResponse(
        UUID id,
        String name,
        @Schema(description = "When the workspace was added to the connection")
                Instant grantedAt) {}
