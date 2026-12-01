// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.service;

import com.libreoutbox.campaigns.model.CampaignRef;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.config.NodeRole;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Advances running campaigns ({@code libreoutbox.campaigns.dispatch-interval}): every cycle claims
 * due campaigns and runs one cycle of each. Nothing runs when {@code libreoutbox.delivery.enabled}
 * is {@code false}; tests call {@link #dispatchOnce()}.
 */
@Slf4j
@Component
@ConditionalOnNodeRole(NodeRole.WORKER)
public class CampaignDispatcher {
    private final CampaignClaimer claimer;
    private final CampaignRunner runner;
    private final boolean enabled;

    public CampaignDispatcher(
            CampaignClaimer claimer, CampaignRunner runner, LibreOutboxProperties properties) {
        this.claimer = claimer;
        this.runner = runner;
        this.enabled = properties.delivery().enabled();
    }

    @Scheduled(
            fixedDelayString = "${libreoutbox.campaigns.dispatch-interval:PT5S}",
            initialDelayString = "${libreoutbox.campaigns.dispatch-interval:PT5S}")
    public void poll() {
        if (!enabled) {
            return;
        }

        try {
            dispatchOnce();
        } catch (RuntimeException exception) {
            log.warn("Campaign dispatch failed: {}", exception.getClass().getName());
        }
    }

    /**
     * Runs one cycle synchronously.
     *
     * @return the number of campaigns claimed
     */
    public int dispatchOnce() {
        List<CampaignRef> claimed = claimer.claim();

        for (CampaignRef campaign : claimed) {
            try {
                runner.run(campaign);
            } catch (RuntimeException exception) {
                // The next cycle retries; one campaign must never stop the others.
                log.warn(
                        "Dispatch of campaign {} failed: {}",
                        campaign.campaignId(),
                        exception.getClass().getName());
            } finally {
                claimer.release(campaign);
            }
        }

        return claimed.size();
    }
}
