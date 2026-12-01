// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.spi.events;

import java.util.UUID;

/**
 * An outbound email was accepted for delivery. Published after the transaction commits; private
 * editions may listen to it.
 */
public record MessageAcceptedEvent(UUID workspaceId, UUID messageId, String origin) {}
