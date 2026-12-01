// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api;

import com.libreoutbox.common.api.SortPolicy;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.workspaces.api.dto.AcceptInvitationRequest;
import com.libreoutbox.workspaces.api.dto.CreateInvitationRequest;
import com.libreoutbox.workspaces.api.dto.CreatedInvitationResponse;
import com.libreoutbox.workspaces.api.dto.InvitationLookupResponse;
import com.libreoutbox.workspaces.api.dto.InvitationResponse;
import com.libreoutbox.workspaces.api.dto.WorkspaceSummaryResponse;
import com.libreoutbox.workspaces.service.InvitationService;
import com.libreoutbox.workspaces.service.WorkspaceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Invitations to join a workspace. */
@Tag(name = "Invitations")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequiredArgsConstructor
public class InvitationController {
    /** Backed by ix_invitations_workspace_created. */
    static final SortPolicy SORT = SortPolicy.newestFirst();

    private final InvitationService invitations;
    private final WorkspaceService workspaces;

    @Operation(
            summary = "List pending invitations, newest first",
            description = "Sortable by createdAt (default, descending).")
    @ApiResponse(responseCode = "200", description = "A page of pending invitations")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid sort",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser() and @authz.canIn(#workspaceId, 'members:manage')")
    @GetMapping("/v1/workspaces/{workspaceId}/invitations")
    public PageResponse<InvitationResponse> list(
            @PathVariable UUID workspaceId, @ParameterObject Pageable pageable) {
        return invitations.listPending(workspaceId, SORT.apply(pageable));
    }

    @Operation(summary = "Invite a person; the accept URL is returned once")
    @ApiResponse(responseCode = "201", description = "Invitation created")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid request",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser() and @authz.canIn(#workspaceId, 'members:manage')")
    @PostMapping("/v1/workspaces/{workspaceId}/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedInvitationResponse create(
            @PathVariable UUID workspaceId, @Valid @RequestBody CreateInvitationRequest request) {
        return invitations.create(
                workspaceId, CurrentPrincipal.userId(), request.email(), request.role());
    }

    @Operation(summary = "Revoke an invitation")
    @ApiResponse(responseCode = "204", description = "Revoked")
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser() and @authz.canIn(#workspaceId, 'members:manage')")
    @DeleteMapping("/v1/workspaces/{workspaceId}/invitations/{invitationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable UUID workspaceId, @PathVariable UUID invitationId) {
        invitations.revoke(workspaceId, invitationId);
    }

    @Operation(
            summary = "Look up a pending invitation by its token",
            description =
                    "Public: the token from the invitation link is the credential. Returns the"
                            + " workspace name, invited email, role and expiry, so the dashboard's"
                            + " accept page (<dashboard>/invitations/accept?token=...) can offer"
                            + " sign-in (then POST /v1/invitations/accept) or account creation"
                            + " (POST /v1/invitations/register).")
    @ApiResponse(responseCode = "200", description = "The pending invitation")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid request",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Unknown, expired, revoked or used invitation",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("permitAll()")
    @PostMapping("/v1/invitations/lookup")
    public InvitationLookupResponse lookup(@Valid @RequestBody AcceptInvitationRequest request) {
        return invitations.lookup(request.token());
    }

    @Operation(summary = "Accept an invitation as the signed-in user")
    @ApiResponse(responseCode = "200", description = "Joined; the caller's workspaces")
    @ApiResponse(
            responseCode = "403",
            description = "Invitation for another email",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Unknown, expired or used invitation",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser()")
    @PostMapping("/v1/invitations/accept")
    public List<WorkspaceSummaryResponse> accept(
            @Valid @RequestBody AcceptInvitationRequest request) {
        invitations.accept(CurrentPrincipal.userId(), request.token());

        return workspaces.listForUser(CurrentPrincipal.userId());
    }
}
