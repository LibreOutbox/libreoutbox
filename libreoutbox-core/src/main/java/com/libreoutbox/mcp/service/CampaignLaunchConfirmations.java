// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.service;

import com.libreoutbox.audiences.api.dto.AudienceEstimateResponse;
import com.libreoutbox.audiences.api.dto.AudienceResponse;
import com.libreoutbox.audiences.mapper.AudienceMapper;
import com.libreoutbox.audiences.service.AudienceEvaluationService;
import com.libreoutbox.audiences.service.AudienceService;
import com.libreoutbox.campaigns.api.dto.CampaignResponse;
import com.libreoutbox.campaigns.api.dto.LaunchCampaignRequest;
import com.libreoutbox.campaigns.model.CampaignStatus;
import com.libreoutbox.campaigns.service.CampaignLaunchService;
import com.libreoutbox.campaigns.service.CampaignService;
import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.crypto.SecureTokens;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.mcp.api.dto.CampaignLaunchPreparation;
import com.libreoutbox.mcp.config.McpProperties;
import com.libreoutbox.mcp.entity.McpConfirmation;
import com.libreoutbox.mcp.repository.McpConfirmationRepository;
import com.libreoutbox.templates.api.dto.TemplateResponse;
import com.libreoutbox.templates.service.TemplateService;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The two-step launch guard of marketing campaigns over MCP: {@code prepare} pins what the user is
 * shown (campaign version, recipient estimate, start time) behind a one-time token and sends
 * nothing; {@code confirm} launches only with that token, from the same credential, before it
 * expires and while the campaign is unchanged. The launch itself re-checks the recipient estimate,
 * so a changed audience fails instead of sending to more people than the user approved.
 */
@Service
public class CampaignLaunchConfirmations {
    static final String ACTION = "campaign.launch";
    static final String TOKEN_PREFIX = "lomc_";
    static final String INSTRUCTIONS =
            "Nothing was sent. Show this summary to the user (campaign, template, audience,"
                    + " eligible recipients, start time) and call confirm_campaign_launch with the"
                    + " confirmationToken only after the user explicitly approves it.";

    private final McpConfirmationRepository confirmations;
    private final CampaignService campaigns;
    private final CampaignLaunchService launches;
    private final AudienceService audiences;
    private final AudienceEvaluationService evaluation;
    private final TemplateService templates;
    private final McpProperties properties;
    private final Clock clock;
    private final TransactionTemplate checks;

    public CampaignLaunchConfirmations(
            McpConfirmationRepository confirmations,
            CampaignService campaigns,
            CampaignLaunchService launches,
            AudienceService audiences,
            AudienceEvaluationService evaluation,
            TemplateService templates,
            McpProperties properties,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.confirmations = confirmations;
        this.campaigns = campaigns;
        this.launches = launches;
        this.audiences = audiences;
        this.evaluation = evaluation;
        this.templates = templates;
        this.properties = properties;
        this.clock = clock;
        this.checks = new TransactionTemplate(transactionManager);
    }

    @Transactional
    public CampaignLaunchPreparation prepare(
            UUID workspaceId, UUID credentialId, UUID campaignId, Instant scheduledAt) {
        CampaignResponse campaign = campaigns.get(workspaceId, campaignId);

        if (campaign.status() != CampaignStatus.DRAFT) {
            throw ApiException.conflict("Only draft campaigns can be launched.");
        }

        TemplateResponse template = templates.get(workspaceId, campaign.templateId());

        if (template.publishedRevision() == null) {
            throw ApiException.precondition("Publish the campaign's template first.");
        }

        AudienceResponse audience = audiences.get(workspaceId, campaign.audienceId());
        AudienceEstimateResponse estimate =
                AudienceMapper.toResponse(evaluation.estimate(workspaceId, audience.definition()));

        if (estimate.eligible() == 0) {
            throw ApiException.precondition("The audience has no eligible contacts.");
        }

        Instant now = clock.instant();
        Instant startsAt = scheduledAt == null || scheduledAt.isBefore(now) ? null : scheduledAt;
        String token = TOKEN_PREFIX + SecureTokens.urlSafe();
        Instant expiresAt = now.plus(properties.confirmationTtl());
        confirmations.save(
                new McpConfirmation(
                        workspaceId,
                        Hashes.sha256Hex(token),
                        ACTION,
                        campaignId,
                        truncate(campaign.updatedAt()),
                        credentialId,
                        estimate.eligible(),
                        startsAt,
                        expiresAt));

        return new CampaignLaunchPreparation(
                campaign,
                template.name(),
                template.publishedRevision(),
                audience.name(),
                estimate,
                startsAt,
                token,
                expiresAt,
                INSTRUCTIONS);
    }

    /**
     * Checks the token and the campaign, then launches; the token is used up in the launching
     * transaction, so it stays usable when the launch fails.
     */
    public CampaignResponse confirm(
            UUID workspaceId, UUID credentialId, UUID campaignId, String token) {
        String tokenHash = Hashes.sha256Hex(token);
        McpConfirmation confirmation =
                Objects.requireNonNull(
                        checks.execute(tx ->
                                requireUsable(tokenHash, workspaceId, credentialId, campaignId)));
        CampaignResponse campaign = campaigns.get(workspaceId, campaignId);

        if (!truncate(campaign.updatedAt()).equals(truncate(confirmation.getTargetUpdatedAt()))) {
            throw ApiException.precondition(
                    "The campaign changed after the launch was prepared; prepare it again and"
                            + " show the user the new summary.");
        }

        return launches.launch(
                workspaceId,
                campaignId,
                new LaunchCampaignRequest(
                        confirmation.getScheduledAt(), confirmation.getExpectedCount()),
                () ->
                        requireUsable(tokenHash, workspaceId, credentialId, campaignId)
                                .setUsedAt(clock.instant()));
    }

    /** The locked confirmation when the token can still launch this campaign. */
    private McpConfirmation requireUsable(
            String tokenHash, UUID workspaceId, UUID credentialId, UUID campaignId) {
        return confirmations
                .findLocked(tokenHash, workspaceId)
                .filter(c -> isUsable(c, credentialId, campaignId))
                .orElseThrow(() ->
                        ApiException.precondition(
                                "The confirmation token is invalid, used or expired; prepare the"
                                        + " launch again."));
    }

    /** Deletes expired confirmations. */
    @Transactional
    public int deleteExpired() {
        return confirmations.deleteExpired(clock.instant());
    }

    private boolean isUsable(McpConfirmation confirmation, UUID credentialId, UUID campaignId) {
        return ACTION.equals(confirmation.getAction())
                && confirmation.getTargetId().equals(campaignId)
                && confirmation.getUsedAt() == null
                && clock.instant().isBefore(confirmation.getExpiresAt())
                && Objects.equals(confirmation.getCredentialId(), credentialId);
    }

    private static Instant truncate(Instant instant) {
        return instant.truncatedTo(ChronoUnit.MILLIS);
    }
}
