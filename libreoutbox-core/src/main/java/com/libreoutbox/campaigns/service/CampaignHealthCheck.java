// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.service;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.campaigns.entity.Campaign;
import com.libreoutbox.campaigns.model.CampaignPauseReason;
import com.libreoutbox.campaigns.model.CampaignRef;
import com.libreoutbox.campaigns.model.CampaignStatus;
import com.libreoutbox.campaigns.policy.CampaignGuardrailPolicy;
import com.libreoutbox.campaigns.repository.CampaignRepository;
import com.libreoutbox.messaging.model.CampaignMessageStats;
import com.libreoutbox.messaging.service.MessageStatsService;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Pauses a sending campaign whose hard bounce or complaint rate exceeds its threshold. */
@Slf4j
@Component
public class CampaignHealthCheck {
    private final CampaignRepository campaigns;
    private final MessageStatsService stats;
    private final AuditService audit;
    private final TransactionTemplate transaction;

    public CampaignHealthCheck(
            CampaignRepository campaigns,
            MessageStatsService stats,
            AuditService audit,
            PlatformTransactionManager transactionManager) {
        this.campaigns = campaigns;
        this.stats = stats;
        this.audit = audit;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** True while the campaign keeps sending. */
    public boolean check(CampaignRef ref) {
        return Boolean.TRUE.equals(transaction.execute(tx -> checkLocked(ref)));
    }

    private boolean checkLocked(CampaignRef ref) {
        Campaign campaign =
                campaigns
                        .findLockedByIdAndWorkspaceId(ref.campaignId(), ref.workspaceId())
                        .orElse(null);

        if (campaign == null || campaign.getStatus() != CampaignStatus.SENDING) {
            return false;
        }

        CampaignMessageStats counts = stats.campaignStats(ref.workspaceId(), ref.campaignId());
        Optional<CampaignPauseReason> breach =
                CampaignGuardrailPolicy.breach(
                        counts.sent() + counts.failed(),
                        counts.bounced(),
                        counts.complained(),
                        campaign.guardrails());

        if (breach.isEmpty()) {
            return true;
        }

        campaign.pause(breach.get());
        audit.record(
                ref.workspaceId(),
                "campaign.auto_paused",
                CampaignService.AUDIT_TARGET,
                ref.campaignId());
        log.info("Campaign {} paused: {}", ref.campaignId(), breach.get());

        return false;
    }
}
