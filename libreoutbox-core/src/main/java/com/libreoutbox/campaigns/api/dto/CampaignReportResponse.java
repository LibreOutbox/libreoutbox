// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.api.dto;

import com.libreoutbox.campaigns.model.CampaignStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Dispatch progress, delivery and engagement of a campaign. Test sends are never counted.
 *
 * @param recipients captured recipients
 * @param pending captured recipients not dispatched yet
 * @param queued messages waiting for or in delivery
 * @param sent messages submitted to the provider
 * @param failed messages that failed permanently (including hard bounces)
 * @param skipped recipients not sent to: suppressed or unsubscribed addresses, erased contacts and
 *     contacts the template could not be rendered for
 * @param cancelled recipients and queued messages cancelled with the campaign
 * @param submitted messages with a final delivery outcome: {@code sent + failed}
 * @param delivered messages accepted and not bounced; SMTP has no delivery receipts, so this equals
 *     {@code sent}
 * @param opened distinct messages opened by a person (privacy-proxy prefetches excluded)
 * @param clicked distinct messages with a tracked click
 * @param bounced distinct messages that hard-bounced
 * @param complained distinct messages reported as spam (0 until providers report complaints)
 * @param unsubscribed distinct messages whose unsubscribe link was used
 */
@Schema(description = "Dispatch progress, delivery and engagement of a campaign")
public record CampaignReportResponse(
        UUID campaignId,
        CampaignStatus status,
        @Nullable Long expectedRecipients,
        long recipients,
        long pending,
        long queued,
        long sent,
        long failed,
        long skipped,
        long cancelled,
        long submitted,
        long delivered,
        long opened,
        long clicked,
        long bounced,
        long complained,
        long unsubscribed,
        CampaignRatesResponse rates) {}
