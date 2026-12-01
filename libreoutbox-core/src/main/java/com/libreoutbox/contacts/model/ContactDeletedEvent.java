// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.model;

import java.util.UUID;

/**
 * A contact was erased. Listeners must delete personal data they keep about it. Published inside
 * the transaction that made the change, so listeners can join it ({@code @EventListener}) or react
 * after commit ({@code @TransactionalEventListener}).
 */
public record ContactDeletedEvent(UUID workspaceId, UUID contactId) {}
