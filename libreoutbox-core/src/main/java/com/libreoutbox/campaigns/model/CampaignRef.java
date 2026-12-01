// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.model;

import java.time.Instant;
import java.util.UUID;

/**
 * A campaign claimed by this instance's dispatcher.
 *
 * @param leaseUntil the stored claim; releasing compares it so a claim taken over by another
 *     instance after expiry is left alone
 * @param workUntil when this instance stops starting new work on the campaign, well before the
 *     claim expires
 */
public record CampaignRef(
        UUID workspaceId, UUID campaignId, Instant leaseUntil, Instant workUntil) {}
