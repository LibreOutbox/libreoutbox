// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.api;

import com.libreoutbox.campaigns.api.dto.CampaignRecipientResponse;
import com.libreoutbox.campaigns.api.dto.CampaignReportResponse;
import com.libreoutbox.campaigns.api.dto.CampaignResponse;
import com.libreoutbox.campaigns.api.dto.CampaignTestResponse;
import com.libreoutbox.campaigns.api.dto.CreateCampaignRequest;
import com.libreoutbox.campaigns.api.dto.LaunchCampaignRequest;
import com.libreoutbox.campaigns.api.dto.ResumeCampaignRequest;
import com.libreoutbox.campaigns.api.dto.TestCampaignRequest;
import com.libreoutbox.campaigns.api.dto.UpdateCampaignRequest;
import com.libreoutbox.campaigns.model.CampaignStatus;
import com.libreoutbox.campaigns.model.RecipientStatus;
import com.libreoutbox.campaigns.service.CampaignLaunchService;
import com.libreoutbox.campaigns.service.CampaignReportService;
import com.libreoutbox.campaigns.service.CampaignService;
import com.libreoutbox.campaigns.service.CampaignTestService;
import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.SortPolicy;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Campaigns (one-off marketing broadcasts to an audience) of the selected workspace. */
@Tag(name = "Campaigns")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/campaigns")
@RequiredArgsConstructor
public class CampaignController {
    /** Backed by ix_campaigns_workspace_created and ix_campaigns_workspace_name. */
    static final SortPolicy SORT = SortPolicy.newestFirst("name");

    private final CampaignService campaigns;
    private final CampaignLaunchService launches;
    private final CampaignTestService tests;
    private final CampaignReportService reports;

    @Operation(
            summary = "List campaigns, newest first",
            description =
                    "q matches the exact campaign id or the start of its name (ignoring case)."
                            + " Sortable by createdAt (default, descending) and name.")
    @ApiResponse(responseCode = "200", description = "A page of campaigns")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid filter or sort",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('campaigns:read')")
    @GetMapping
    public PageResponse<CampaignResponse> list(
            @Parameter(description = "Only campaigns in this status")
                    @RequestParam(required = false)
                    CampaignStatus status,
            @Parameter(description = "Campaign id or start of the name")
                    @RequestParam(required = false)
                    @Size(max = SearchTerm.MAX_LENGTH)
                    String q,
            @ParameterObject Pageable pageable) {
        return campaigns.list(CurrentPrincipal.workspaceId(), status, q, SORT.apply(pageable));
    }

    @Operation(summary = "Create a draft campaign")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(
            responseCode = "400",
            description =
                    "Invalid campaign; field codes NOT_FOUND, NOT_PUBLISHED, NOT_MARKETING,"
                            + " ARCHIVED and UNAVAILABLE describe unusable references",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('campaigns:write')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CampaignResponse create(@Valid @RequestBody CreateCampaignRequest request) {
        return campaigns.create(
                CurrentPrincipal.workspaceId(), CurrentPrincipal.get().userId(), request);
    }

    @Operation(summary = "Get a campaign")
    @ApiResponse(responseCode = "200", description = "The campaign")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('campaigns:read')")
    @GetMapping("/{id}")
    public CampaignResponse get(@PathVariable UUID id) {
        return campaigns.get(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Update a draft or scheduled campaign",
            description = "A scheduled campaign returns to DRAFT and must be launched again.")
    @ApiResponse(responseCode = "200", description = "The updated campaign")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid update",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The campaign is no longer editable",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('campaigns:write')")
    @PatchMapping("/{id}")
    public CampaignResponse update(
            @PathVariable UUID id, @Valid @RequestBody UpdateCampaignRequest request) {
        return campaigns.update(CurrentPrincipal.workspaceId(), id, request);
    }

    @Operation(
            summary = "Delete a draft campaign",
            description = "Launched campaigns cannot be deleted; cancel them instead.")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The campaign is not a draft",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('campaigns:write')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        campaigns.delete(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Send test copies",
            description =
                    "Renders the campaign for each address: existing contacts get a queued TEST"
                            + " message, other addresses a copy for a transient contact, sent"
                            + " right away and marked [Test]. Test copies are never tracked (no"
                            + " open pixel, original links, a placeholder unsubscribe link and no"
                            + " List-Unsubscribe header) and never count in reports.")
    @ApiResponse(responseCode = "200", description = "One outcome per address")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid addresses (at most 10)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "412",
            description = "The template is not published or the provider cannot be used",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('campaigns:write') and @authz.can('messages:send')")
    @PostMapping("/{id}/test")
    public CampaignTestResponse test(
            @PathVariable UUID id, @Valid @RequestBody TestCampaignRequest request) {
        return tests.test(CurrentPrincipal.workspaceId(), id, request);
    }

    @Operation(
            summary = "Launch a draft campaign",
            description =
                    "Pins the published template revision and the audience definition, then"
                            + " schedules the campaign or starts it right away.")
    @ApiResponse(responseCode = "200", description = "The scheduled or sending campaign")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid request",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The campaign is not a draft",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "412",
            description =
                    "expectedRecipients differs from the current estimate (the message contains"
                            + " it), the audience has no eligible contacts, or the template,"
                            + " audience or provider can no longer be used",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('campaigns:launch')")
    @PostMapping("/{id}/launch")
    public CampaignResponse launch(
            @PathVariable UUID id, @Valid @RequestBody LaunchCampaignRequest request) {
        return launches.launch(CurrentPrincipal.workspaceId(), id, request);
    }

    @Operation(
            summary = "Pause a sending campaign",
            description = "Stops dispatching; messages already queued still go out.")
    @ApiResponse(responseCode = "200", description = "The paused campaign")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The campaign is not sending",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('campaigns:launch')")
    @PostMapping("/{id}/pause")
    public CampaignResponse pause(@PathVariable UUID id) {
        return campaigns.pause(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Resume a paused campaign",
            description = "Optionally with new auto-pause thresholds.")
    @ApiResponse(responseCode = "200", description = "The sending campaign")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid thresholds",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The campaign is not paused",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('campaigns:launch')")
    @PostMapping("/{id}/resume")
    public CampaignResponse resume(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ResumeCampaignRequest request) {
        return campaigns.resume(CurrentPrincipal.workspaceId(), id, request);
    }

    @Operation(
            summary = "Cancel a scheduled, sending or paused campaign",
            description = "Pending recipients and queued messages are cancelled.")
    @ApiResponse(responseCode = "200", description = "The cancelled campaign")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The campaign cannot be cancelled in its status",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('campaigns:launch')")
    @PostMapping("/{id}/cancel")
    public CampaignResponse cancel(@PathVariable UUID id) {
        return campaigns.cancel(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(summary = "Get the report of a campaign")
    @ApiResponse(responseCode = "200", description = "The report")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('campaigns:read')")
    @GetMapping("/{id}/report")
    public CampaignReportResponse report(@PathVariable UUID id) {
        return reports.report(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "List the recipients of a campaign in capture order",
            description =
                    "Cursor-paged (a campaign can have millions of recipients, so pages are not"
                            + " counted; the report has the totals per status).")
    @ApiResponse(responseCode = "200", description = "A page of recipients")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid cursor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('campaigns:read') and @authz.can('contacts:read')")
    @GetMapping("/{id}/recipients")
    public PageResponse<CampaignRecipientResponse> recipients(
            @PathVariable UUID id,
            @Parameter(description = "Only recipients in this status")
                    @RequestParam(required = false)
                    RecipientStatus status,
            @ParameterObject @Valid CursorRequest paging) {
        return reports.recipients(CurrentPrincipal.workspaceId(), id, status, paging);
    }
}
