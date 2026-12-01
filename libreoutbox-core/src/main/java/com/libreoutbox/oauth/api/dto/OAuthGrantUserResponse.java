// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The user who authorized a client. */
public record OAuthGrantUserResponse(
        UUID id, @Nullable String email, @Nullable String displayName) {}
