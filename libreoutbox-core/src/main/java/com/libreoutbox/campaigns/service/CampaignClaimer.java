// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.service;

import com.libreoutbox.campaigns.config.CampaignProperties;
import com.libreoutbox.campaigns.entity.Campaign;
import com.libreoutbox.campaigns.model.CampaignRef;
import com.libreoutbox.campaigns.model.CampaignStatus;
import com.libreoutbox.campaigns.repository.CampaignRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Claims campaigns for this instance's dispatcher with a lease stored on the campaign row. Claiming
 * locks the rows and skips rows locked by other instances, so every campaign is dispatched by one
 * instance at a time; a crashed instance's claim expires after {@code libreoutbox.campaigns.lease}.
 */
@Component
@RequiredArgsConstructor
public class CampaignClaimer {
    private final CampaignRepository campaigns;
    private final CampaignProperties properties;
    private final Clock clock;

    /** Claims due scheduled and sending campaigns without a live claim. */
    @Transactional
    public List<CampaignRef> claim() {
        // Millisecond precision survives the database round trip, so release can compare it.
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        Instant leaseUntil = now.plus(properties.lease());
        Instant workUntil = now.plus(properties.lease().dividedBy(2));
        List<Campaign> due =
                campaigns.findDispatchable(
                        CampaignStatus.SENDING,
                        CampaignStatus.SCHEDULED,
                        now,
                        Limit.of(properties.claimBatchSize()));

        return due.stream()
                .map(campaign -> {
                    campaign.claimDispatch(leaseUntil);

                    return new CampaignRef(
                            campaign.getWorkspaceId(), campaign.getId(), leaseUntil, workUntil);
                })
                .toList();
    }

    /** Ends this instance's claim, unless another instance took the campaign over. */
    @Transactional
    public void release(CampaignRef ref) {
        campaigns
                .findLockedByIdAndWorkspaceId(ref.campaignId(), ref.workspaceId())
                .filter(campaign -> ref.leaseUntil().equals(campaign.getDispatchLeaseUntil()))
                .ifPresent(Campaign::releaseDispatch);
    }
}
