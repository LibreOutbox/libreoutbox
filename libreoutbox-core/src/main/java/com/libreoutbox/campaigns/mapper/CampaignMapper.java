// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.mapper;

import com.libreoutbox.campaigns.api.dto.CampaignGuardrailsRequest;
import com.libreoutbox.campaigns.api.dto.CampaignGuardrailsResponse;
import com.libreoutbox.campaigns.api.dto.CampaignRecipientResponse;
import com.libreoutbox.campaigns.api.dto.CampaignResponse;
import com.libreoutbox.campaigns.entity.Campaign;
import com.libreoutbox.campaigns.entity.CampaignRecipient;
import com.libreoutbox.campaigns.model.Guardrails;
import com.libreoutbox.messaging.model.MessageDeliveryState;
import org.jspecify.annotations.Nullable;

/** Maps campaign entities to API responses. */
public final class CampaignMapper {
    private CampaignMapper() {}

    public static CampaignResponse toResponse(Campaign campaign) {
        Guardrails guardrails = campaign.guardrails();

        return new CampaignResponse(
                campaign.getId(),
                campaign.getName(),
                campaign.getStatus(),
                campaign.getPauseReason(),
                campaign.getTemplateId(),
                campaign.getTemplateKey(),
                campaign.getTemplateRevisionId(),
                campaign.getAudienceId(),
                campaign.getProviderId(),
                campaign.getData(),
                campaign.getMaxSendsPerMinute(),
                new CampaignGuardrailsResponse(
                        guardrails.maxHardBounceRate(),
                        guardrails.maxComplaintRate(),
                        guardrails.minimumSubmitted()),
                campaign.getScheduledAt(),
                campaign.getStartedAt(),
                campaign.getCompletedAt(),
                campaign.getExpectedRecipients(),
                campaign.getCapturedRecipients(),
                campaign.isAudienceCaptured(),
                campaign.getCreatedBy(),
                campaign.getCreatedAt(),
                campaign.getUpdatedAt());
    }

    public static CampaignRecipientResponse toResponse(
            CampaignRecipient recipient,
            @Nullable String email,
            @Nullable MessageDeliveryState messageStatus) {
        return new CampaignRecipientResponse(
                recipient.getId(),
                recipient.getContactId(),
                email,
                recipient.getStatus(),
                recipient.getSkipReason(),
                recipient.getMessageId(),
                messageStatus,
                recipient.getQueuedAt(),
                recipient.getCreatedAt());
    }

    /** The current thresholds with the requested ones applied; a null request changes nothing. */
    public static Guardrails merge(Guardrails current, CampaignGuardrailsRequest request) {
        if (request == null) {
            return current;
        }

        return new Guardrails(
                request.maxHardBounceRate() == null
                        ? current.maxHardBounceRate()
                        : request.maxHardBounceRate(),
                request.maxComplaintRate() == null
                        ? current.maxComplaintRate()
                        : request.maxComplaintRate(),
                request.minimumSubmitted() == null
                        ? current.minimumSubmitted()
                        : request.minimumSubmitted());
    }
}
