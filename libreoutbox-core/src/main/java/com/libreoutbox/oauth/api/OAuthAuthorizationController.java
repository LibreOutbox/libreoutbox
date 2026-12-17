// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api;

import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.oauth.api.dto.OAuthErrorResponse;
import com.libreoutbox.oauth.config.OAuthEndpoints;
import com.libreoutbox.oauth.model.AuthorizeParameters;
import com.libreoutbox.oauth.model.OAuthException;
import com.libreoutbox.oauth.security.OAuthRateLimits;
import com.libreoutbox.oauth.service.AuthorizationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * The OAuth authorization endpoint (RFC 6749 section 3.1) of the embedded server, below the MCP
 * area ({@code /mcp/oauth/authorize}): a plain {@code @Controller}, so the central {@code /api}
 * prefix (for {@code @RestController}s) does not apply.
 */
@Tag(name = "OAuth authorization server")
@Controller
@ResponseBody
@ConditionalOnNodeRole(NodeRole.API)
@ConditionalOnBooleanProperty(name = "libreoutbox.oauth.enabled", matchIfMissing = true)
@RequiredArgsConstructor
public class OAuthAuthorizationController {
    private final AuthorizationService authorizations;
    private final OAuthRateLimits rateLimits;

    @Operation(
            summary = "Start an authorization (authorization code flow with PKCE)",
            description =
                    "Validates the request and redirects the browser to the dashboard's consent"
                            + " page (libreoutbox.oauth.consent-url) with ?request=<handle>. Errors"
                            + " are redirected to the client's registered redirect URI (with state"
                            + " and iss) once it is known, otherwise to the consent page with"
                            + " ?error=<code>. PKCE with S256 is required.")
    @ApiResponse(responseCode = "302", description = "Redirect to the consent page or the client")
    @ApiResponse(responseCode = "429", description = "Too many requests from this address")
    @PreAuthorize("permitAll()")
    @GetMapping(OAuthEndpoints.AUTHORIZE_PATH)
    public ResponseEntity<Void> authorize(
            @Parameter(description = "Must be code")
                    @RequestParam(name = "response_type", required = false)
                    String responseType,
            @RequestParam(name = "client_id", required = false) String clientId,
            @RequestParam(name = "redirect_uri", required = false) String redirectUri,
            @Parameter(description = "Space-separated scopes (permission names)")
                    @RequestParam(required = false)
                    String scope,
            @RequestParam(required = false) String state,
            @RequestParam(name = "code_challenge", required = false) String codeChallenge,
            @Parameter(description = "Must be S256")
                    @RequestParam(name = "code_challenge_method", required = false)
                    String codeChallengeMethod,
            @Parameter(description = "The MCP server URL (RFC 8707)")
                    @RequestParam(required = false)
                    String resource,
            HttpServletRequest request) {
        rateLimits.checkAuthorization(request);
        String location =
                authorizations.authorize(
                        new AuthorizeParameters(
                                responseType,
                                clientId,
                                redirectUri,
                                scope,
                                state,
                                codeChallenge,
                                codeChallengeMethod,
                                resource));

        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(location))
                .cacheControl(CacheControl.noStore())
                .build();
    }

    /** OAuth errors in the OAuth format (RFC 6749 section 5.2). */
    @ExceptionHandler(OAuthException.class)
    public ResponseEntity<OAuthErrorResponse> oauthError(OAuthException exception) {
        return OAuthProtocolErrors.response(exception);
    }
}
