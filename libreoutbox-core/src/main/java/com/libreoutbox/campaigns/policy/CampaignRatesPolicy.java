// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.policy;

import com.libreoutbox.campaigns.api.dto.CampaignRatesResponse;

/**
 * Rates with explicit denominators: delivery, bounces and complaints per submitted message; opens,
 * clicks and unsubscribes per delivered message; click-to-open per opened message. A rate is null
 * while its denominator is zero.
 */
public final class CampaignRatesPolicy {
    private static final double PRECISION = 10_000d;

    private CampaignRatesPolicy() {}

    public static CampaignRatesResponse rates(
            long submitted,
            long delivered,
            long bounced,
            long complained,
            long opened,
            long clicked,
            long unsubscribed) {
        return new CampaignRatesResponse(
                rate(delivered, submitted),
                rate(bounced, submitted),
                rate(complained, submitted),
                rate(opened, delivered),
                rate(clicked, delivered),
                rate(clicked, opened),
                rate(unsubscribed, delivered));
    }

    static Double rate(long count, long total) {
        return total == 0 ? null : Math.round(count * PRECISION / total) / PRECISION;
    }
}
