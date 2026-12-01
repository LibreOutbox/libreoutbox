// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.policy;

/**
 * How many recipients a campaign may dispatch now: its per-minute limit minus the messages it
 * queued during the last minute (a sliding window), and at most one batch per cycle. Campaign
 * messages are queued with bulk priority, so transactional and sequence email is delivered first.
 */
public final class CampaignPacingPolicy {
    private CampaignPacingPolicy() {}

    public static int budget(int maxSendsPerMinute, long queuedLastMinute, int batchSize) {
        long remaining = maxSendsPerMinute - queuedLastMinute;

        return (int) Math.max(0, Math.min(remaining, batchSize));
    }
}
