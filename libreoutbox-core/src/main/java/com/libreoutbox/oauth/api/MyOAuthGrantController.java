// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api;

import com.libreoutbox.common.api.Pagination;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.oauth.api.dto.OAuthGrantResponse;
import com.libreoutbox.oauth.api.dto.UpdateOAuthGrantWorkspacesRequest;
import com.libreoutbox.oauth.service.GrantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The signed-in user's own connections (OAuth grants of MCP clients) across all their workspaces:
 * listing them, changing the workspaces each may use and revoking them.
 */
@Tag(name = "Connected clients")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/auth/me/oauth-grants")
@RequiredArgsConstructor
public class MyOAuthGrantController {
    private final GrantService grants;

    @Operation(
            summary = "List my active connections, newest first",
            description = "Each connection lists every workspace it may use.")
    @ApiResponse(responseCode = "200", description = "A page of connections")
    @ApiResponse(
            responseCode = "401",
            description = "Not signed in",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser()")
    @GetMapping
    public PageResponse<OAuthGrantResponse> list(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return grants.listForUser(CurrentPrincipal.userId(), Pagination.newestFirst(page, size));
    }

    @Operation(summary = "Get one of my active connections")
    @ApiResponse(responseCode = "200", description = "The connection")
    @ApiResponse(
            responseCode = "401",
            description = "Not signed in",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found, revoked or expired",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser()")
    @GetMapping("/{id}")
    public OAuthGrantResponse get(@PathVariable UUID id) {
        return grants.getOwn(CurrentPrincipal.userId(), id);
    }

    @Operation(
            summary = "Replace the workspaces one of my connections may use",
            description =
                    "Takes effect on the client's next tool call. Added workspaces must be ones"
                            + " the user belongs to (field code NOT_A_MEMBER otherwise). To remove"
                            + " every workspace, revoke the connection.")
    @ApiResponse(responseCode = "200", description = "The updated connection")
    @ApiResponse(
            responseCode = "400",
            description = "workspaceIds empty, too long or with a workspace the user left",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "401",
            description = "Not signed in",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "CSRF token missing",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found, revoked or expired",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser()")
    @PutMapping("/{id}/workspaces")
    public OAuthGrantResponse updateWorkspaces(
            @PathVariable UUID id, @Valid @RequestBody UpdateOAuthGrantWorkspacesRequest request) {
        return grants.updateOwnWorkspaces(CurrentPrincipal.userId(), id, request.workspaceIds());
    }

    @Operation(
            summary = "Revoke one of my connections",
            description = "The client's tokens stop working immediately, in every workspace.")
    @ApiResponse(responseCode = "204", description = "Revoked")
    @ApiResponse(
            responseCode = "401",
            description = "Not signed in",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser()")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable UUID id) {
        grants.revokeOwn(CurrentPrincipal.userId(), id);
    }
}
