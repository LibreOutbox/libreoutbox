// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.api.dto;

import java.util.UUID;

/** The signed-in user. */
public record UserResponse(UUID id, String email, String displayName) {}
