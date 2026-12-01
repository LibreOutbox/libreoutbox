// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.model;

/** Why a recipient was skipped. */
public enum RecipientSkipReason {
    /** The address is suppressed or the contact withdrew consent (the message is SUPPRESSED). */
    SUPPRESSED,
    /** The contact was erased before it was dispatched. */
    CONTACT_ERASED,
    /** The contact no longer exists. */
    CONTACT_NOT_FOUND,
    /** The template could not be rendered for this contact. */
    RENDER_FAILED,
    /** The rendered email was too large. */
    CONTENT_TOO_LARGE,
    /** A message with the recipient's idempotency key exists with different content. */
    IDEMPOTENCY_CONFLICT
}
