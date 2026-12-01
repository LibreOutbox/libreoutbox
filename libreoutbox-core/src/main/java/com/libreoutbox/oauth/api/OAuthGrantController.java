// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api;

import com.libreoutbox.common.api.Pagination;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.oauth.api.dto.ConnectedClientResponse;
import com.libreoutbox.oauth.api.dto.OAuthGrantResponse;
import com.libreoutbox.oauth.api.dto.OAuthWorkspaceAccessRemovedResponse;
import com.libreoutbox.oauth.service.GrantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Connections (OAuth grants of MCP clients) with access to the selected workspace, for its
 * administrators. A connection may also use other workspaces of its user; administrators only see
 * and remove their own workspace, so the user keeps access to the others. Like API keys they are
 * credentials, so they need {@code api-keys:manage}.
 */
@Tag(name = "Connected clients")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/oauth")
@RequiredArgsConstructor
public class OAuthGrantController {
    private final GrantService grants;

    @Operation(
            summary = "List active connections with access to the workspace, newest first",
            description =
                    "Optionally only the connections of one client (OAuthClient id) or one user."
                            + " workspaces lists only this workspace.")
    @ApiResponse(responseCode = "200", description = "A page of connections")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('api-keys:manage')")
    @GetMapping("/grants")
    public PageResponse<OAuthGrantResponse> list(
            @Parameter(description = "Only connections of this client (OAuthClient id)")
                    @RequestParam(required = false)
                    UUID clientId,
            @Parameter(description = "Only connections of this user")
                    @RequestParam(required = false)
                    UUID userId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return grants.listForWorkspace(
                CurrentPrincipal.workspaceId(),
                clientId,
                userId,
                Pagination.newestFirst(page, size));
    }

    @Operation(summary = "Get an active connection with access to the workspace")
    @ApiResponse(responseCode = "200", description = "The connection")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found, revoked, expired or without access to the workspace",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('api-keys:manage')")
    @GetMapping("/grants/{id}")
    public OAuthGrantResponse get(@PathVariable UUID id) {
        return grants.getInWorkspace(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Remove the workspace from a connection",
            description =
                    "The connection loses access to this workspace immediately; its other"
                            + " workspaces are unaffected. A connection left without workspaces is"
                            + " revoked.")
    @ApiResponse(responseCode = "200", description = "Removed")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found or without access to the workspace",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('api-keys:manage')")
    @DeleteMapping("/grants/{id}")
    public OAuthWorkspaceAccessRemovedResponse removeWorkspace(@PathVariable UUID id) {
        return grants.removeWorkspace(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Remove the workspace from every connection",
            description =
                    "Every connection loses access to this workspace immediately; connections"
                            + " left without workspaces are revoked.")
    @ApiResponse(responseCode = "200", description = "Removed (possibly from no connection)")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('api-keys:manage')")
    @DeleteMapping("/grants")
    public OAuthWorkspaceAccessRemovedResponse removeWorkspaceFromAll() {
        return grants.removeWorkspaceFromAll(CurrentPrincipal.workspaceId());
    }

    @Operation(summary = "List clients with connections to the workspace, most recently used first")
    @ApiResponse(responseCode = "200", description = "Connected clients")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('api-keys:manage')")
    @GetMapping("/clients")
    public List<ConnectedClientResponse> clients() {
        return grants.connectedClients(CurrentPrincipal.workspaceId());
    }

    @Operation(
            summary = "Remove the workspace from every connection of a client",
            description =
                    "Disconnects the client from this workspace for every user; their other"
                            + " workspaces are unaffected and connections left without workspaces"
                            + " are revoked.")
    @ApiResponse(responseCode = "200", description = "Removed")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "The client has no active connection with access to the workspace",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('api-keys:manage')")
    @DeleteMapping("/clients/{id}")
    public OAuthWorkspaceAccessRemovedResponse disconnect(@PathVariable UUID id) {
        return grants.removeWorkspaceFromClient(CurrentPrincipal.workspaceId(), id);
    }
}
