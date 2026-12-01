// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.model;

/**
 * Lifecycle of a campaign: {@code DRAFT -> SCHEDULED -> SENDING <-> PAUSED -> COMPLETED}, or {@code
 * CANCELLED}. Only drafts (and scheduled campaigns, which return to draft) can be edited.
 */
public enum CampaignStatus {
    /** Being prepared; editable. */
    DRAFT,
    /** Launched with a future start time; editing returns it to draft. */
    SCHEDULED,
    /** Capturing recipients and dispatching messages. */
    SENDING,
    /** Dispatch stopped by a person or a guardrail; messages already queued still go out. */
    PAUSED,
    /** Every recipient was dispatched or skipped. */
    COMPLETED,
    /** Stopped for good; pending recipients and queued messages were cancelled. */
    CANCELLED
}
