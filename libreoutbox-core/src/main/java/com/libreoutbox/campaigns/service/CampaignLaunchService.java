// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.service;

import com.libreoutbox.audiences.model.AudienceSnapshot;
import com.libreoutbox.audiences.service.AudienceEvaluationService;
import com.libreoutbox.audiences.service.AudienceService;
import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.campaigns.api.dto.CampaignResponse;
import com.libreoutbox.campaigns.api.dto.LaunchCampaignRequest;
import com.libreoutbox.campaigns.entity.Campaign;
import com.libreoutbox.campaigns.mapper.CampaignMapper;
import com.libreoutbox.campaigns.model.CampaignAction;
import com.libreoutbox.campaigns.policy.CampaignLifecyclePolicy;
import com.libreoutbox.campaigns.repository.CampaignRepository;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.providers.service.ProviderResolver;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.model.TemplateSummary;
import com.libreoutbox.templates.service.TemplateRenderingService;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Launches draft campaigns. The caller confirms the number of eligible recipients it reviewed; the
 * launch fails when the audience changed since, so a campaign never reaches an unexpected number of
 * people. Launching pins the published template revision and copies the audience definition.
 *
 * <p>The estimate scans every contact of the workspace, so it runs first in its own read-only
 * transaction; a second, short transaction locks the campaign, checks it again, requires the
 * audience it estimated to be unchanged and launches.
 */
@Service
public class CampaignLaunchService {
    private record Launchable(TemplateSummary template, AudienceSnapshot audience) {}

    private record Estimated(AudienceSnapshot audience, long eligible) {}

    private final CampaignRepository campaigns;
    private final TemplateRenderingService templates;
    private final AudienceService audiences;
    private final AudienceEvaluationService evaluation;
    private final ProviderResolver providers;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate review;
    private final TransactionTemplate commit;

    public CampaignLaunchService(
            CampaignRepository campaigns,
            TemplateRenderingService templates,
            AudienceService audiences,
            AudienceEvaluationService evaluation,
            ProviderResolver providers,
            AuditService audit,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.campaigns = campaigns;
        this.templates = templates;
        this.audiences = audiences;
        this.evaluation = evaluation;
        this.providers = providers;
        this.audit = audit;
        this.clock = clock;
        this.review = new TransactionTemplate(transactionManager);
        this.review.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.review.setReadOnly(true);
        this.commit = new TransactionTemplate(transactionManager);
    }

    /**
     * Launches the campaign.
     *
     * @throws ApiException {@code NOT_FOUND}, {@code CONFLICT} when the campaign is not a draft,
     *     {@code PRECONDITION_FAILED} when the template, audience or provider can no longer be
     *     used, the audience has no eligible contacts or changed during the launch, or {@code
     *     expectedRecipients} differs from the current estimate (the message contains the current
     *     number)
     */
    public CampaignResponse launch(
            UUID workspaceId, UUID campaignId, LaunchCampaignRequest request) {
        return launch(workspaceId, campaignId, request, () -> {});
    }

    /**
     * Launches the campaign like {@link #launch(UUID, UUID, LaunchCampaignRequest)} and runs {@code
     * beforeLaunch} first inside the launching transaction, so its changes commit only with the
     * launch (and an exception from it cancels the launch).
     */
    public CampaignResponse launch(
            UUID workspaceId,
            UUID campaignId,
            LaunchCampaignRequest request,
            Runnable beforeLaunch) {
        Estimated estimated =
                Objects.requireNonNull(
                        review.execute(tx -> estimate(workspaceId, campaignId, request)));

        return Objects.requireNonNull(
                commit.execute(tx -> {
                    beforeLaunch.run();

                    return launchLocked(workspaceId, campaignId, request, estimated);
                }));
    }

    private CampaignResponse launchLocked(
            UUID workspaceId, UUID campaignId, LaunchCampaignRequest request, Estimated estimated) {
        Campaign campaign = requireLocked(workspaceId, campaignId);
        Launchable launchable = requireLaunchable(campaign);
        requireSameAudience(estimated.audience(), launchable.audience());

        Instant now = clock.instant();
        Instant startAt =
                request.scheduledAt() == null || request.scheduledAt().isBefore(now)
                        ? now
                        : request.scheduledAt();
        campaign.launch(
                launchable.template().publishedRevisionId(),
                launchable.template().key(),
                launchable.audience().definition(),
                estimated.eligible(),
                startAt,
                now);
        audit.record(workspaceId, "campaign.launched", CampaignService.AUDIT_TARGET, campaignId);

        return CampaignMapper.toResponse(campaigns.saveAndFlush(campaign));
    }

    private Estimated estimate(UUID workspaceId, UUID campaignId, LaunchCampaignRequest request) {
        Campaign campaign =
                campaigns
                        .findByIdAndWorkspaceId(campaignId, workspaceId)
                        .orElseThrow(() -> ApiException.notFound("Campaign"));
        Launchable launchable = requireLaunchable(campaign);
        long eligible = requireExpectedRecipients(campaign, launchable.audience(), request);

        return new Estimated(launchable.audience(), eligible);
    }

    private Campaign requireLocked(UUID workspaceId, UUID campaignId) {
        return campaigns
                .findLockedByIdAndWorkspaceId(campaignId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("Campaign"));
    }

    private Launchable requireLaunchable(Campaign campaign) {
        CampaignLifecyclePolicy.require(campaign.getStatus(), CampaignAction.LAUNCH);
        TemplateSummary template = requireTemplate(campaign);
        AudienceSnapshot audience = requireAudience(campaign);
        requireProvider(campaign);

        return new Launchable(template, audience);
    }

    private static void requireSameAudience(AudienceSnapshot estimated, AudienceSnapshot current) {
        if (!estimated.id().equals(current.id())
                || !estimated.definition().equals(current.definition())) {
            throw ApiException.precondition(
                    "The audience changed during the launch; review the campaign and launch it"
                            + " again.");
        }
    }

    private TemplateSummary requireTemplate(Campaign campaign) {
        return templates
                .find(campaign.getWorkspaceId(), campaign.getTemplateId())
                .filter(template -> template.publishedRevisionId() != null)
                .filter(template -> template.publishedCategory() == TemplateCategory.MARKETING)
                .orElseThrow(() ->
                        ApiException.precondition(
                                "The template no longer exists, is not published or is not a"
                                        + " MARKETING template."));
    }

    private AudienceSnapshot requireAudience(Campaign campaign) {
        return audiences
                .find(campaign.getWorkspaceId(), campaign.getAudienceId())
                .filter(audience -> audience.archivedAt() == null)
                .orElseThrow(() ->
                        ApiException.precondition("The audience no longer exists or is archived."));
    }

    private void requireProvider(Campaign campaign) {
        if (!providers.isUsable(campaign.getWorkspaceId(), campaign.getProviderId())) {
            throw ApiException.precondition(
                    campaign.getProviderId() == null
                            ? "The workspace has no usable default provider."
                            : "The provider does not exist or is disabled.");
        }
    }

    private long requireExpectedRecipients(
            Campaign campaign, AudienceSnapshot audience, LaunchCampaignRequest request) {
        long eligible =
                evaluation.estimate(campaign.getWorkspaceId(), audience.definition()).eligible();

        if (eligible == 0) {
            throw ApiException.precondition("The audience has no eligible contacts.");
        }

        if (eligible != request.expectedRecipients()) {
            throw ApiException.precondition(
                    "The audience now has "
                            + eligible
                            + " eligible recipients; review the campaign and launch it again with"
                            + " expectedRecipients "
                            + eligible
                            + ".");
        }

        return eligible;
    }
}
