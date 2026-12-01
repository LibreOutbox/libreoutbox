// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.spi.events;

import java.util.UUID;

/**
 * A user joined a workspace. Published after the transaction commits; private editions may listen
 * to it.
 */
public record MemberJoinedEvent(UUID workspaceId, UUID userId, String role) {}
