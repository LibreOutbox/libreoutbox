// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** A scope with a description for the consent screen. */
public record OAuthScopeResponse(
        @Schema(example = "contacts:read") String scope,
        @Schema(example = "View contacts") String description) {}
