// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.service;

import com.libreoutbox.audiences.model.AudienceBatch;
import com.libreoutbox.audiences.service.AudienceEvaluationService;
import com.libreoutbox.campaigns.config.CampaignProperties;
import com.libreoutbox.campaigns.entity.Campaign;
import com.libreoutbox.campaigns.entity.CampaignRecipient;
import com.libreoutbox.campaigns.model.CampaignRef;
import com.libreoutbox.campaigns.model.CampaignStatus;
import com.libreoutbox.campaigns.repository.CampaignRecipientRepository;
import com.libreoutbox.campaigns.repository.CampaignRepository;
import java.time.Clock;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Captures the recipients of a sending campaign from the audience definition copied at launch:
 * contacts that match and are subscribed, active and not suppressed when capture reaches them. Each
 * page is stored together with the scan cursor in one transaction, so capture resumes after a
 * restart without duplicates, and contacts created behind the cursor are not added.
 */
@Component
public class CampaignCapture {
    private enum State {
        STOPPED,
        CAPTURING,
        CAPTURED
    }

    private final CampaignRepository campaigns;
    private final CampaignRecipientRepository recipients;
    private final AudienceEvaluationService evaluation;
    private final CampaignProperties properties;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public CampaignCapture(
            CampaignRepository campaigns,
            CampaignRecipientRepository recipients,
            AudienceEvaluationService evaluation,
            CampaignProperties properties,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.campaigns = campaigns;
        this.recipients = recipients;
        this.evaluation = evaluation;
        this.properties = properties;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Captures up to {@code capture-pages-per-cycle} pages.
     *
     * @return true once every recipient is captured and the campaign is still sending
     */
    public boolean capture(CampaignRef ref) {
        for (int page = 0; page < properties.capturePagesPerCycle(); page++) {
            if (!clock.instant().isBefore(ref.workUntil())) {
                return false;
            }

            State state = transaction.execute(tx -> capturePage(ref));

            if (state != State.CAPTURING) {
                return state == State.CAPTURED;
            }
        }

        return false;
    }

    private State capturePage(CampaignRef ref) {
        Campaign campaign =
                campaigns
                        .findLockedByIdAndWorkspaceId(ref.campaignId(), ref.workspaceId())
                        .orElse(null);

        if (campaign == null || campaign.getStatus() != CampaignStatus.SENDING) {
            return State.STOPPED;
        }

        if (campaign.isAudienceCaptured()) {
            return State.CAPTURED;
        }

        AudienceBatch batch =
                evaluation.eligibleAfter(
                        ref.workspaceId(),
                        campaign.getAudienceDefinition(),
                        campaign.getCaptureCursor(),
                        properties.captureBatchSize());
        recipients.saveAll(
                batch.contacts().stream()
                        .map(contact ->
                                new CampaignRecipient(
                                        ref.workspaceId(), ref.campaignId(), contact.id()))
                        .toList());
        campaign.recordCapture(batch.cursor(), batch.contacts().size(), batch.done());

        return batch.done() ? State.CAPTURED : State.CAPTURING;
    }
}
