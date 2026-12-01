// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** A client connected to the workspace by one or more users. */
public record ConnectedClientResponse(
        OAuthClientSummaryResponse client,
        @Schema(description = "Active grants of the client in the workspace") long activeGrants,
        @Nullable Instant lastUsedAt) {}
