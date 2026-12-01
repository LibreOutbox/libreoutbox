// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.policy;

import com.libreoutbox.campaigns.model.CampaignPauseReason;
import com.libreoutbox.campaigns.model.Guardrails;
import java.util.Optional;

/**
 * Decides when a sending campaign must stop for a person to review it. Rates use submitted messages
 * (sent or failed) as the denominator and are only checked once enough messages were submitted for
 * a meaningful rate. Mailbox providers throttle or block senders above roughly 0.3% complaints,
 * hence the conservative defaults.
 */
public final class CampaignGuardrailPolicy {
    private CampaignGuardrailPolicy() {}

    public static Optional<CampaignPauseReason> breach(
            long submitted, long bounced, long complained, Guardrails guardrails) {
        if (submitted == 0 || submitted < guardrails.minimumSubmitted()) {
            return Optional.empty();
        }

        if (rate(bounced, submitted) > guardrails.maxHardBounceRate()) {
            return Optional.of(CampaignPauseReason.BOUNCE_RATE);
        }

        if (rate(complained, submitted) > guardrails.maxComplaintRate()) {
            return Optional.of(CampaignPauseReason.COMPLAINT_RATE);
        }

        return Optional.empty();
    }

    private static double rate(long count, long total) {
        return (double) count / total;
    }
}
