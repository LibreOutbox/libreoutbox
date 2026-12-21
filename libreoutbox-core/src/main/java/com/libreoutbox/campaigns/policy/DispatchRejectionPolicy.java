// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.policy;

import com.libreoutbox.campaigns.model.CampaignPauseReason;
import com.libreoutbox.campaigns.model.RecipientSkipReason;
import com.libreoutbox.messaging.model.MessageRejectedException.Reason;
import java.util.Optional;

/**
 * What a rejected campaign message means: problems every recipient would hit (template, provider,
 * usage allowance) pause the campaign for a person to fix; problems of one contact skip that
 * recipient and dispatch continues.
 */
public final class DispatchRejectionPolicy {
    private DispatchRejectionPolicy() {}

    /** The pause reason for campaign-wide rejections, or empty for per-recipient ones. */
    public static Optional<CampaignPauseReason> pauseReason(Reason reason) {
        return switch (reason) {
            case TEMPLATE_UNAVAILABLE -> Optional.of(CampaignPauseReason.TEMPLATE_UNAVAILABLE);
            case PROVIDER_UNAVAILABLE -> Optional.of(CampaignPauseReason.PROVIDER_UNAVAILABLE);
            case USAGE_LIMIT_REACHED -> Optional.of(CampaignPauseReason.USAGE_LIMIT_REACHED);
            case CONTACT_NOT_FOUND,
                    RENDER_FAILED,
                    CONTENT_TOO_LARGE,
                    EXPIRED,
                    IDEMPOTENCY_CONFLICT ->
                    Optional.empty();
        };
    }

    /** The skip reason for per-recipient rejections. */
    public static RecipientSkipReason skipReason(Reason reason) {
        return switch (reason) {
            case CONTACT_NOT_FOUND -> RecipientSkipReason.CONTACT_NOT_FOUND;
            case CONTENT_TOO_LARGE -> RecipientSkipReason.CONTENT_TOO_LARGE;
            case IDEMPOTENCY_CONFLICT -> RecipientSkipReason.IDEMPOTENCY_CONFLICT;
            // Campaign messages have no deadline, so EXPIRED does not happen here.
            case RENDER_FAILED,
                    TEMPLATE_UNAVAILABLE,
                    PROVIDER_UNAVAILABLE,
                    USAGE_LIMIT_REACHED,
                    EXPIRED ->
                    RecipientSkipReason.RENDER_FAILED;
        };
    }
}
