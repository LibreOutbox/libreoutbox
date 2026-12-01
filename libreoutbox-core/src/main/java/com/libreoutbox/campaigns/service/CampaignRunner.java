// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.service;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.campaigns.entity.Campaign;
import com.libreoutbox.campaigns.model.CampaignRef;
import com.libreoutbox.campaigns.model.CampaignStatus;
import com.libreoutbox.campaigns.model.RecipientStatus;
import com.libreoutbox.campaigns.repository.CampaignRecipientRepository;
import com.libreoutbox.campaigns.repository.CampaignRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Advances one claimed campaign by a cycle: start it when it is due, capture its recipients, check
 * its guardrails, dispatch a paced batch and complete it when no recipient is pending. Each step
 * runs in its own transaction and locks the campaign row, so people's pause and cancel requests
 * take effect between steps (and between recipients).
 */
@Component
public class CampaignRunner {
    private final CampaignRepository campaigns;
    private final CampaignRecipientRepository recipients;
    private final CampaignCapture capture;
    private final CampaignHealthCheck health;
    private final CampaignSender sender;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public CampaignRunner(
            CampaignRepository campaigns,
            CampaignRecipientRepository recipients,
            CampaignCapture capture,
            CampaignHealthCheck health,
            CampaignSender sender,
            AuditService audit,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.campaigns = campaigns;
        this.recipients = recipients;
        this.capture = capture;
        this.health = health;
        this.sender = sender;
        this.audit = audit;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public void run(CampaignRef ref) {
        CampaignStatus status = transaction.execute(tx -> startIfDue(ref));

        if (status != CampaignStatus.SENDING || !capture.capture(ref) || !health.check(ref)) {
            return;
        }

        sender.send(ref);
        transaction.executeWithoutResult(tx -> completeIfDone(ref));
    }

    private CampaignStatus startIfDue(CampaignRef ref) {
        Campaign campaign = lock(ref);

        if (campaign == null) {
            return null;
        }

        Instant now = clock.instant();

        if (campaign.getStatus() == CampaignStatus.SCHEDULED
                && !campaign.getScheduledAt().isAfter(now)) {
            campaign.start(now);
            audit.record(
                    ref.workspaceId(),
                    "campaign.started",
                    CampaignService.AUDIT_TARGET,
                    ref.campaignId());
        }

        return campaign.getStatus();
    }

    private void completeIfDone(CampaignRef ref) {
        Campaign campaign = lock(ref);
        boolean done =
                campaign != null
                        && campaign.getStatus() == CampaignStatus.SENDING
                        && campaign.isAudienceCaptured()
                        && !recipients.existsByWorkspaceIdAndCampaignIdAndStatus(
                                ref.workspaceId(), ref.campaignId(), RecipientStatus.PENDING);

        if (done) {
            campaign.complete(clock.instant());
            audit.record(
                    ref.workspaceId(),
                    "campaign.completed",
                    CampaignService.AUDIT_TARGET,
                    ref.campaignId());
        }
    }

    private Campaign lock(CampaignRef ref) {
        return campaigns
                .findLockedByIdAndWorkspaceId(ref.campaignId(), ref.workspaceId())
                .orElse(null);
    }
}
