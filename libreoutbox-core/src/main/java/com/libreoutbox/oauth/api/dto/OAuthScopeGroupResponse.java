// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Requested scopes of one product area, for the consent screen. */
public record OAuthScopeGroupResponse(
        @Schema(description = "Stable area key", example = "contacts") String key,
        @Schema(description = "Display name of the area", example = "Contacts and suppressions")
                String label,
        List<OAuthScopeResponse> scopes) {}
