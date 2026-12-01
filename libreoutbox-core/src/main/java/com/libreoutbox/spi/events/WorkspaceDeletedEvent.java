// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.spi.events;

import java.util.UUID;

/**
 * A workspace was deleted. Published inside the deleting transaction, so listeners can join it
 * ({@code @EventListener}) or react after commit ({@code @TransactionalEventListener}); private
 * editions may listen to it.
 */
public record WorkspaceDeletedEvent(UUID workspaceId, String billingRef) {}
