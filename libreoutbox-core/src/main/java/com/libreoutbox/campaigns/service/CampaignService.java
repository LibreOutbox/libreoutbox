// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.service;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.campaigns.api.dto.CampaignResponse;
import com.libreoutbox.campaigns.api.dto.CreateCampaignRequest;
import com.libreoutbox.campaigns.api.dto.ResumeCampaignRequest;
import com.libreoutbox.campaigns.api.dto.UpdateCampaignRequest;
import com.libreoutbox.campaigns.config.CampaignProperties;
import com.libreoutbox.campaigns.entity.Campaign;
import com.libreoutbox.campaigns.mapper.CampaignMapper;
import com.libreoutbox.campaigns.model.CampaignAction;
import com.libreoutbox.campaigns.model.CampaignPauseReason;
import com.libreoutbox.campaigns.model.CampaignStatus;
import com.libreoutbox.campaigns.model.Guardrails;
import com.libreoutbox.campaigns.model.RecipientStatus;
import com.libreoutbox.campaigns.policy.CampaignLifecyclePolicy;
import com.libreoutbox.campaigns.repository.CampaignRecipientRepository;
import com.libreoutbox.campaigns.repository.CampaignRepository;
import com.libreoutbox.campaigns.validation.CampaignReferenceValidator;
import com.libreoutbox.common.api.ListFilters;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.messaging.service.MessageService;
import com.libreoutbox.templates.model.TemplateSummary;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Campaign definitions and the lifecycle actions people take (pause, resume, cancel); launching is
 * {@link CampaignLaunchService}'s and sending the dispatcher's. Every status change locks the
 * campaign row, which serializes it with the dispatcher.
 */
@Service
@RequiredArgsConstructor
public class CampaignService {
    static final String AUDIT_TARGET = "campaign";

    private final CampaignRepository campaigns;
    private final CampaignRecipientRepository recipients;
    private final CampaignReferenceValidator references;
    private final MessageService messages;
    private final AuditService audit;
    private final CampaignProperties properties;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PageResponse<CampaignResponse> list(
            UUID workspaceId, CampaignStatus status, Pageable pageable) {
        return list(workspaceId, status, null, pageable);
    }

    /** A page of campaigns; {@code q} is an exact id or a name prefix (ignoring case). */
    @Transactional(readOnly = true)
    public PageResponse<CampaignResponse> list(
            UUID workspaceId,
            @Nullable CampaignStatus status,
            @Nullable String q,
            Pageable pageable) {
        Specification<Campaign> filter =
                ListFilters.inWorkspace(
                        workspaceId,
                        ListFilters.equalTo("status", status),
                        ListFilters.idOrPrefixIgnoringCase(SearchTerm.of(q).orElse(null), "name"));

        return PageResponse.of(campaigns.findAll(filter, pageable), CampaignMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public CampaignResponse get(UUID workspaceId, UUID campaignId) {
        return CampaignMapper.toResponse(require(workspaceId, campaignId));
    }

    @Transactional
    public CampaignResponse create(
            UUID workspaceId, UUID createdBy, CreateCampaignRequest request) {
        TemplateSummary template =
                references.requireMarketingTemplate(workspaceId, request.templateId());
        references.requireAudience(workspaceId, request.audienceId());
        references.requireProvider(workspaceId, request.providerId());

        Campaign campaign = new Campaign(workspaceId, request.name().trim(), createdBy);
        campaign.useTemplate(template.id(), template.key());
        campaign.useAudience(request.audienceId());
        campaign.useProvider(request.providerId());
        campaign.replaceData(request.data());
        campaign.limitSendsPerMinute(
                request.maxSendsPerMinute() == null
                        ? properties.defaultMaxSendsPerMinute()
                        : request.maxSendsPerMinute());
        campaign.useGuardrails(CampaignMapper.merge(defaultGuardrails(), request.guardrails()));

        return CampaignMapper.toResponse(campaigns.saveAndFlush(campaign));
    }

    /** Changes a draft; a scheduled campaign returns to draft and must be launched again. */
    @Transactional
    public CampaignResponse update(
            UUID workspaceId, UUID campaignId, UpdateCampaignRequest request) {
        Campaign campaign = lock(workspaceId, campaignId);
        CampaignLifecyclePolicy.require(campaign.getStatus(), CampaignAction.EDIT);
        applyReferences(campaign, request);
        applySettings(campaign, request);

        if (campaign.getStatus() == CampaignStatus.SCHEDULED) {
            campaign.returnToDraft();
            audit.record(workspaceId, "campaign.unscheduled", AUDIT_TARGET, campaignId);
        }

        return CampaignMapper.toResponse(campaigns.saveAndFlush(campaign));
    }

    @Transactional
    public void delete(UUID workspaceId, UUID campaignId) {
        Campaign campaign = lock(workspaceId, campaignId);
        CampaignLifecyclePolicy.require(campaign.getStatus(), CampaignAction.DELETE);
        campaigns.delete(campaign);
        audit.record(workspaceId, "campaign.deleted", AUDIT_TARGET, campaignId);
    }

    /** Stops dispatching; messages already queued still go out. */
    @Transactional
    public CampaignResponse pause(UUID workspaceId, UUID campaignId) {
        Campaign campaign = lock(workspaceId, campaignId);
        CampaignLifecyclePolicy.require(campaign.getStatus(), CampaignAction.PAUSE);
        campaign.pause(CampaignPauseReason.MANUAL);
        audit.record(workspaceId, "campaign.paused", AUDIT_TARGET, campaignId);

        return CampaignMapper.toResponse(campaigns.saveAndFlush(campaign));
    }

    /**
     * Continues dispatching, optionally with new thresholds; a campaign paused by a guardrail
     * pauses again on the next check when its thresholds are still exceeded.
     */
    @Transactional
    public CampaignResponse resume(
            UUID workspaceId, UUID campaignId, ResumeCampaignRequest request) {
        Campaign campaign = lock(workspaceId, campaignId);
        CampaignLifecyclePolicy.require(campaign.getStatus(), CampaignAction.RESUME);

        if (request != null) {
            campaign.useGuardrails(
                    CampaignMapper.merge(campaign.guardrails(), request.guardrails()));
        }

        campaign.resume();
        audit.record(workspaceId, "campaign.resumed", AUDIT_TARGET, campaignId);

        return CampaignMapper.toResponse(campaigns.saveAndFlush(campaign));
    }

    /** Ends the campaign: pending recipients and queued messages are cancelled. */
    @Transactional
    public CampaignResponse cancel(UUID workspaceId, UUID campaignId) {
        Campaign campaign = lock(workspaceId, campaignId);
        CampaignLifecyclePolicy.require(campaign.getStatus(), CampaignAction.CANCEL);
        campaign.cancel(clock.instant());
        recipients.transition(
                workspaceId, campaignId, RecipientStatus.PENDING, RecipientStatus.CANCELLED);
        messages.cancelQueuedForCampaign(workspaceId, campaignId);
        audit.record(workspaceId, "campaign.cancelled", AUDIT_TARGET, campaignId);

        return CampaignMapper.toResponse(campaigns.saveAndFlush(campaign));
    }

    Campaign require(UUID workspaceId, UUID campaignId) {
        return campaigns
                .findByIdAndWorkspaceId(campaignId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("Campaign"));
    }

    private Campaign lock(UUID workspaceId, UUID campaignId) {
        return campaigns
                .findLockedByIdAndWorkspaceId(campaignId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("Campaign"));
    }

    private void applyReferences(Campaign campaign, UpdateCampaignRequest request) {
        UUID workspaceId = campaign.getWorkspaceId();

        if (request.templateId() != null) {
            TemplateSummary template =
                    references.requireMarketingTemplate(workspaceId, request.templateId());
            campaign.useTemplate(template.id(), template.key());
        }

        if (request.audienceId() != null) {
            references.requireAudience(workspaceId, request.audienceId());
            campaign.useAudience(request.audienceId());
        }

        if (Boolean.TRUE.equals(request.useDefaultProvider())) {
            if (request.providerId() != null) {
                throw ApiException.invalidField(
                        "useDefaultProvider", "INVALID", "cannot be combined with providerId");
            }

            campaign.useProvider(null);
        } else if (request.providerId() != null) {
            references.requireProvider(workspaceId, request.providerId());
            campaign.useProvider(request.providerId());
        }
    }

    private static void applySettings(Campaign campaign, UpdateCampaignRequest request) {
        if (request.name() != null) {
            campaign.rename(request.name().trim());
        }

        if (request.data() != null) {
            campaign.replaceData(request.data());
        }

        if (request.maxSendsPerMinute() != null) {
            campaign.limitSendsPerMinute(request.maxSendsPerMinute());
        }

        campaign.useGuardrails(CampaignMapper.merge(campaign.guardrails(), request.guardrails()));
    }

    private Guardrails defaultGuardrails() {
        return new Guardrails(
                properties.maxHardBounceRate(),
                properties.maxComplaintRate(),
                properties.minimumSubmitted());
    }
}
