// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.service;

import com.libreoutbox.campaigns.entity.Campaign;
import com.libreoutbox.messaging.model.DeliveryPriority;
import com.libreoutbox.messaging.model.EnqueueCommand;
import com.libreoutbox.messaging.model.MessageOrigin;
import java.util.Map;
import java.util.UUID;

/** Builds the messaging commands of campaign sends and test sends. */
final class CampaignMessageFactory {
    /** The top-level template variable with the campaign's id and name. */
    static final String CAMPAIGN_VARIABLE = "campaign";

    private CampaignMessageFactory() {}

    /**
     * A bulk-priority message of the pinned revision. The idempotency key is derived from the
     * campaign and contact, so a repeated dispatch after a crash returns the existing message.
     */
    static EnqueueCommand recipient(Campaign campaign, String templateKey, UUID contactId) {
        return EnqueueCommand.builder()
                .workspaceId(campaign.getWorkspaceId())
                .contactId(contactId)
                .templateKey(templateKey)
                .templateRevisionId(campaign.getTemplateRevisionId())
                .data(campaign.getData())
                .variables(variables(campaign))
                .origin(MessageOrigin.CAMPAIGN)
                .originRef(campaign.getId().toString())
                .campaignId(campaign.getId())
                .priority(DeliveryPriority.BULK)
                .idempotencyKey("campaign:" + campaign.getId() + ":" + contactId)
                .providerId(campaign.getProviderId())
                .build();
    }

    /**
     * A test copy for an existing contact. It has no campaign id, so reports never count it,
     * standard priority, so it arrives quickly, and the {@code TEST} origin, so it is never
     * tracked.
     */
    static EnqueueCommand test(
            Campaign campaign, String templateKey, UUID revisionId, UUID contactId) {
        return EnqueueCommand.builder()
                .workspaceId(campaign.getWorkspaceId())
                .contactId(contactId)
                .templateKey(templateKey)
                .templateRevisionId(revisionId)
                .data(campaign.getData())
                .variables(variables(campaign))
                .origin(MessageOrigin.TEST)
                .originRef("campaign:" + campaign.getId())
                .priority(DeliveryPriority.STANDARD)
                .providerId(campaign.getProviderId())
                .build();
    }

    static Map<String, Object> variables(Campaign campaign) {
        return Map.of(
                CAMPAIGN_VARIABLE,
                Map.of("id", campaign.getId().toString(), "name", campaign.getName()));
    }
}
