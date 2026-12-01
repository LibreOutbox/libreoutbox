// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api;

import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.oauth.api.dto.AuthorizationDecisionRequest;
import com.libreoutbox.oauth.api.dto.AuthorizationDecisionResponse;
import com.libreoutbox.oauth.api.dto.AuthorizationRequestResponse;
import com.libreoutbox.oauth.service.AuthorizationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The consent screen of the embedded authorization server, rendered by the dashboard: the
 * authorization endpoint redirects to the dashboard with {@code ?request=<handle>}; the dashboard
 * signs the user in, loads the request, lets the user choose the workspaces and scopes and posts
 * the decision, then navigates to the returned redirect URI. One connection (grant) per user and
 * client may use several workspaces; consenting again replaces its workspaces and scopes.
 */
@Tag(name = "OAuth consent")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@ConditionalOnBooleanProperty(name = "libreoutbox.oauth.enabled", matchIfMissing = true)
@RequestMapping("/v1/oauth/authorization-requests")
@RequiredArgsConstructor
public class OAuthConsentController {
    private final AuthorizationService authorizations;

    @Operation(
            summary = "Get a pending authorization request for the consent screen",
            description =
                    "Shows the client (name, home page and logo URL come from its metadata"
                            + " document and are unverified; render the logo only as an image), the"
                            + " redirect host (show it prominently), the requested scopes grouped"
                            + " by area, the user's workspaces with the scopes each role allows and"
                            + " whether the user's existing connection to the client already uses"
                            + " them. For a client identified by a metadata document URL, the"
                            + " document is fetched now.")
    @ApiResponse(responseCode = "200", description = "The request")
    @ApiResponse(
            responseCode = "401",
            description = "Not signed in",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Unknown request",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "Already decided or expired",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "412",
            description =
                    "The client's metadata document is unavailable or invalid, or the redirect URI"
                            + " is not registered",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "429",
            description = "Too many metadata document lookups",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser()")
    @GetMapping("/{handle}")
    public AuthorizationRequestResponse get(
            @Parameter(description = "The request parameter of the consent page URL") @PathVariable
                    String handle) {
        return authorizations.details(handle, CurrentPrincipal.userId());
    }

    @Operation(
            summary = "Approve or deny a pending authorization request",
            description =
                    "Approving lets the client use one or more of the user's workspaces with a"
                            + " subset of the requested scopes; at use time the scopes are limited"
                            + " to the user's role in the workspace a call addresses. When the"
                            + " user already has a connection to the client, approving replaces"
                            + " its workspaces and scopes. Returns the client's redirect URI with"
                            + " the authorization code (or error=access_denied), state and iss;"
                            + " the dashboard navigates to it.")
    @ApiResponse(responseCode = "200", description = "Where to send the browser")
    @ApiResponse(
            responseCode = "400",
            description =
                    "workspaceIds or scopes missing (REQUIRED); workspaceIds with a workspace the"
                            + " user does not belong to (NOT_A_MEMBER); scopes UNKNOWN or"
                            + " NOT_GRANTABLE",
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
            description = "Unknown request",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "Already decided or expired",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser()")
    @PostMapping("/{handle}/decision")
    public AuthorizationDecisionResponse decide(
            @PathVariable String handle,
            @Valid @RequestBody AuthorizationDecisionRequest decision) {
        return new AuthorizationDecisionResponse(
                authorizations.decide(handle, CurrentPrincipal.userId(), decision));
    }
}
