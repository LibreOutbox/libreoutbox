// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api.dto;

import com.libreoutbox.common.security.Role;
import java.time.Instant;
import java.util.UUID;

/** A pending invitation. */
public record InvitationResponse(
        UUID id, String email, Role role, Instant expiresAt, Instant createdAt) {}
