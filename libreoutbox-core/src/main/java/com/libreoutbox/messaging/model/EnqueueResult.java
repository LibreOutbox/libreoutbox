// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

import java.util.UUID;

/**
 * The outcome of {@code MessageService.enqueue}.
 *
 * @param messageId the stored message
 * @param status {@code QUEUED}, or {@code SUPPRESSED} when the address is suppressed or a marketing
 *     message goes to a contact without consent; a repeated idempotent call returns the original
 *     message's current status
 * @param duplicate whether the idempotency key matched an existing message
 */
public record EnqueueResult(UUID messageId, MessageStatus status, boolean duplicate) {}
