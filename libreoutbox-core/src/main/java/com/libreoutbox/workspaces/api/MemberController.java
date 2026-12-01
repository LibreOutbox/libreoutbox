// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api;

import com.libreoutbox.common.api.SortPolicy;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.workspaces.api.dto.MemberResponse;
import com.libreoutbox.workspaces.api.dto.UpdateMemberRequest;
import com.libreoutbox.workspaces.service.MembershipService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Members of a workspace. */
@Tag(name = "Members")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/workspaces/{workspaceId}/members")
@RequiredArgsConstructor
public class MemberController {
    /** Backed by ix_memberships_workspace_created. */
    static final SortPolicy SORT =
            SortPolicy.of(Sort.by(Sort.Direction.ASC, "createdAt"), "createdAt");

    private final MembershipService memberships;

    @Operation(
            summary = "List members, longest-standing first",
            description = "Sortable by createdAt (default, ascending).")
    @ApiResponse(responseCode = "200", description = "A page of members")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid sort",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Not a member",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser() and @authz.canIn(#workspaceId, 'workspace:read')")
    @GetMapping
    public PageResponse<MemberResponse> list(
            @PathVariable UUID workspaceId, @ParameterObject Pageable pageable) {
        return memberships.list(workspaceId, SORT.apply(pageable));
    }

    @Operation(summary = "Change a member's role")
    @ApiResponse(responseCode = "200", description = "Updated")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission or own role",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The last owner cannot be demoted",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser() and @authz.canIn(#workspaceId, 'members:manage')")
    @PatchMapping("/{userId}")
    public MemberResponse update(
            @PathVariable UUID workspaceId,
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateMemberRequest request) {
        return memberships.changeRole(
                workspaceId, CurrentPrincipal.userId(), userId, request.role());
    }

    @Operation(summary = "Remove a member, or leave the workspace when removing yourself")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The last owner cannot leave",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser() and @authz.canIn(#workspaceId, 'workspace:read')")
    @DeleteMapping("/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID workspaceId, @PathVariable UUID userId) {
        memberships.remove(workspaceId, CurrentPrincipal.userId(), userId);
    }
}
