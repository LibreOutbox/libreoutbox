// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.model;

/** Why a campaign is paused. */
public enum CampaignPauseReason {
    /** Paused through the API. */
    MANUAL,
    /** The hard bounce rate exceeded the campaign's threshold. */
    BOUNCE_RATE,
    /** The complaint rate exceeded the campaign's threshold. */
    COMPLAINT_RATE,
    /** The template (or its pinned revision) was deleted. */
    TEMPLATE_UNAVAILABLE,
    /** The provider was deleted or disabled, or the workspace has no default provider. */
    PROVIDER_UNAVAILABLE,
    /** The workspace's email allowance is exhausted. */
    USAGE_LIMIT_REACHED
}
