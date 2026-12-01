// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api;

import com.libreoutbox.campaigns.api.dto.CampaignRecipientResponse;
import com.libreoutbox.campaigns.api.dto.CampaignReportResponse;
import com.libreoutbox.campaigns.api.dto.CampaignResponse;
import com.libreoutbox.campaigns.api.dto.CampaignTestResponse;
import com.libreoutbox.campaigns.api.dto.CreateCampaignRequest;
import com.libreoutbox.campaigns.api.dto.ResumeCampaignRequest;
import com.libreoutbox.campaigns.api.dto.TestCampaignRequest;
import com.libreoutbox.campaigns.api.dto.UpdateCampaignRequest;
import com.libreoutbox.campaigns.model.CampaignStatus;
import com.libreoutbox.campaigns.model.RecipientStatus;
import com.libreoutbox.campaigns.service.CampaignReportService;
import com.libreoutbox.campaigns.service.CampaignService;
import com.libreoutbox.campaigns.service.CampaignTestService;
import com.libreoutbox.common.api.Pagination;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.mcp.api.dto.CampaignLaunchPreparation;
import com.libreoutbox.mcp.api.dto.DeletedResponse;
import com.libreoutbox.mcp.engine.McpToolParams;
import com.libreoutbox.mcp.engine.McpToolSet;
import com.libreoutbox.mcp.service.CampaignLaunchConfirmations;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * MCP tools for marketing campaigns. Launching follows a two-step guard: {@code
 * prepare_campaign_launch} returns a summary and a one-time token, and {@code
 * confirm_campaign_launch} sends only with that token after the user approved the summary.
 */
@Component
@Validated
@RequiredArgsConstructor
public class CampaignTools implements McpToolSet {
    private final CampaignService campaigns;
    private final CampaignTestService tests;
    private final CampaignReportService reports;
    private final CampaignLaunchConfirmations launches;

    @McpTool(
            name = "list_campaigns",
            title = "List campaigns",
            description =
                    "List campaigns, newest first, optionally by status (DRAFT, SCHEDULED, SENDING,"
                            + " PAUSED, COMPLETED, CANCELLED).",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('campaigns:read')")
    public PageResponse<CampaignResponse> listCampaigns(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Only this status", required = false) CampaignStatus status,
            @McpToolParam(description = "Zero-based page; default 0", required = false) @Min(0)
                    Integer page,
            @McpToolParam(description = "Page size 1-100; default 20", required = false)
                    @Min(1)
                    @Max(100)
                    Integer size) {
        return campaigns.list(workspaceId, status, Pagination.newestFirst(page, size));
    }

    @McpTool(
            name = "get_campaign",
            title = "Get campaign",
            description = "Get a campaign with its state, schedule, guardrails and pause reason.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('campaigns:read')")
    public CampaignResponse getCampaign(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Campaign id") @NotNull UUID campaignId) {
        return campaigns.get(workspaceId, campaignId);
    }

    @McpTool(
            name = "create_campaign",
            title = "Create draft campaign",
            description =
                    "Create a draft campaign from a published MARKETING template and an audience."
                            + " Nothing is sent until a launch is prepared and confirmed.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('campaigns:write')")
    public CampaignResponse createCampaign(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(
                            description =
                                    "name, templateId, audienceId, optional data,"
                                            + " maxSendsPerMinute and guardrails")
                    @Valid
                    @NotNull
                    CreateCampaignRequest campaign) {
        LibreOutboxPrincipal principal = CurrentPrincipal.get();

        return campaigns.create(workspaceId, principal.userId(), campaign);
    }

    @McpTool(
            name = "update_campaign",
            title = "Update draft campaign",
            description =
                    "Change a draft campaign. A prepared launch becomes invalid and must be"
                            + " prepared and approved again.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('campaigns:write')")
    public CampaignResponse updateCampaign(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Campaign id") @NotNull UUID campaignId,
            @McpToolParam(description = "Fields to change") @Valid @NotNull
                    UpdateCampaignRequest changes) {
        return campaigns.update(workspaceId, campaignId, changes);
    }

    @McpTool(
            name = "delete_campaign",
            title = "Delete draft campaign",
            description =
                    "Delete a draft campaign. Started campaigns cannot be deleted; cancel them"
                            + " instead. Confirm with the user first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('campaigns:write')")
    public DeletedResponse deleteCampaign(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Campaign id") @NotNull UUID campaignId) {
        campaigns.delete(workspaceId, campaignId);

        return DeletedResponse.of(campaignId);
    }

    @McpTool(
            name = "send_campaign_test",
            title = "Send campaign test email",
            description =
                    "Send real test copies of the campaign to up to 10 addresses (ask the user which"
                            + " ones). Consent and suppressions still apply; tests never count in"
                            + " the report.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = false,
                            openWorldHint = true))
    @PreAuthorize("@authz.can('campaigns:write') and @authz.can('messages:send')")
    public CampaignTestResponse sendCampaignTest(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Campaign id") @NotNull UUID campaignId,
            @McpToolParam(description = "1 to 10 email addresses") @Valid @NotNull
                    TestCampaignRequest recipients) {
        return tests.test(workspaceId, campaignId, recipients);
    }

    @McpTool(
            name = "prepare_campaign_launch",
            title = "Prepare campaign launch",
            description =
                    "Step 1 of 2. Check the draft campaign, estimate its recipients and return a"
                            + " launch summary with a one-time confirmationToken. Sends nothing."
                            + " Show the summary to the user and get their explicit approval before"
                            + " confirm_campaign_launch.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('campaigns:launch')")
    public CampaignLaunchPreparation prepareCampaignLaunch(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Draft campaign id") @NotNull UUID campaignId,
            @McpToolParam(
                            description = "When to start (ISO-8601); omit to start on confirmation",
                            required = false)
                    Instant scheduledAt) {
        LibreOutboxPrincipal principal = CurrentPrincipal.get();

        return launches.prepare(workspaceId, principal.credentialId(), campaignId, scheduledAt);
    }

    @McpTool(
            name = "confirm_campaign_launch",
            title = "Confirm campaign launch",
            description =
                    "Step 2 of 2. Launch the prepared campaign: it sends to real recipients at the"
                            + " start time or right away. Only call after the user explicitly"
                            + " approved the summary of prepare_campaign_launch. Tokens expire, are"
                            + " single-use and become invalid when the campaign or its audience"
                            + " changes.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = false,
                            openWorldHint = true))
    @PreAuthorize("@authz.can('campaigns:launch')")
    public CampaignResponse confirmCampaignLaunch(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Prepared campaign id") @NotNull UUID campaignId,
            @McpToolParam(description = "confirmationToken from prepare_campaign_launch")
                    @NotBlank
                    @Size(max = 100)
                    String confirmationToken) {
        LibreOutboxPrincipal principal = CurrentPrincipal.get();

        return launches.confirm(
                workspaceId, principal.credentialId(), campaignId, confirmationToken);
    }

    @McpTool(
            name = "pause_campaign",
            title = "Pause campaign",
            description =
                    "Pause a sending campaign. Recipients not yet dispatched wait; messages already"
                            + " queued still go out.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('campaigns:launch')")
    public CampaignResponse pauseCampaign(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Campaign id") @NotNull UUID campaignId) {
        return campaigns.pause(workspaceId, campaignId);
    }

    @McpTool(
            name = "resume_campaign",
            title = "Resume campaign",
            description =
                    "Resume a paused campaign, which continues sending to real recipients. After an"
                            + " automatic pause (BOUNCE_RATE, COMPLAINT_RATE) unchanged guardrails"
                            + " pause it again. Confirm with the user first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = true,
                            openWorldHint = true))
    @PreAuthorize("@authz.can('campaigns:launch')")
    public CampaignResponse resumeCampaign(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Campaign id") @NotNull UUID campaignId,
            @McpToolParam(description = "Optional new guardrails", required = false) @Valid
                    ResumeCampaignRequest options) {
        return campaigns.resume(
                workspaceId,
                campaignId,
                options == null ? new ResumeCampaignRequest(null) : options);
    }

    @McpTool(
            name = "cancel_campaign",
            title = "Cancel campaign",
            description =
                    "Cancel a scheduled, sending or paused campaign permanently; unsent recipients"
                            + " and queued messages are cancelled. Cannot be undone. Confirm with"
                            + " the user first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('campaigns:launch')")
    public CampaignResponse cancelCampaign(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Campaign id") @NotNull UUID campaignId) {
        return campaigns.cancel(workspaceId, campaignId);
    }

    @McpTool(
            name = "get_campaign_report",
            title = "Get campaign report",
            description =
                    "Campaign statistics: recipients, dispatch progress, sent, failed, delivered,"
                            + " opened, clicked, bounced, complained, unsubscribed and rates (absent"
                            + " while a denominator is 0). Feedback arrives with delay.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('campaigns:read')")
    public CampaignReportResponse getCampaignReport(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Campaign id") @NotNull UUID campaignId) {
        return reports.report(workspaceId, campaignId);
    }

    @McpTool(
            name = "list_campaign_recipients",
            title = "List campaign recipients",
            description = "List a campaign's recipients, optionally by status.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('campaigns:read') and @authz.can('contacts:read')")
    public PageResponse<CampaignRecipientResponse> listCampaignRecipients(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Campaign id") @NotNull UUID campaignId,
            @McpToolParam(description = "Only this status", required = false)
                    RecipientStatus status,
            @McpToolParam(description = "Zero-based page; default 0", required = false) @Min(0)
                    Integer page,
            @McpToolParam(description = "Page size 1-100; default 20", required = false)
                    @Min(1)
                    @Max(100)
                    Integer size) {
        return reports.recipients(
                workspaceId,
                campaignId,
                status,
                Pagination.of(page, size, Sort.by(Sort.Direction.ASC, "id")));
    }
}
