// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api;

import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.oauth.api.dto.OAuthErrorResponse;
import com.libreoutbox.oauth.api.dto.TokenResponse;
import com.libreoutbox.oauth.config.OAuthEndpoints;
import com.libreoutbox.oauth.model.OAuthException;
import com.libreoutbox.oauth.model.TokenRequest;
import com.libreoutbox.oauth.security.OAuthRateLimits;
import com.libreoutbox.oauth.service.TokenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.util.UriUtils;

/**
 * The token endpoint (RFC 6749 section 3.2) and the revocation endpoint (RFC 7009). Clients are
 * public: they identify with {@code client_id} (in the body or as the HTTP Basic user name) and
 * prove possession of the code with PKCE; secrets are ignored. Served below the MCP area ({@code
 * /mcp/oauth/...}): a plain {@code @Controller}, so the central {@code /api} prefix (for
 * {@code @RestController}s) does not apply.
 */
@Tag(name = "OAuth authorization server")
@Controller
@ResponseBody
@ConditionalOnNodeRole(NodeRole.API)
@ConditionalOnBooleanProperty(name = "libreoutbox.oauth.enabled", matchIfMissing = true)
@RequiredArgsConstructor
public class OAuthTokenController {
    private static final String BASIC = "Basic ";

    private final TokenService tokens;
    private final OAuthRateLimits rateLimits;

    @Operation(
            summary = "Exchange an authorization code or refresh token for tokens",
            description =
                    "grant_type=authorization_code (code, redirect_uri, client_id, code_verifier,"
                            + " resource) or grant_type=refresh_token (refresh_token, client_id,"
                            + " optional narrower scope, resource). Refresh tokens rotate: each"
                            + " can be used once, and reusing one revokes the grant.")
    @ApiResponse(responseCode = "200", description = "Tokens")
    @ApiResponse(
            responseCode = "400",
            description =
                    "invalid_request, invalid_grant, unsupported_grant_type, invalid_scope or"
                            + " invalid_target",
            content = @Content(schema = @Schema(implementation = OAuthErrorResponse.class)))
    @ApiResponse(
            responseCode = "401",
            description = "invalid_client",
            content = @Content(schema = @Schema(implementation = OAuthErrorResponse.class)))
    @ApiResponse(
            responseCode = "429",
            description = "temporarily_unavailable (rate limited)",
            content = @Content(schema = @Schema(implementation = OAuthErrorResponse.class)))
    @PreAuthorize("permitAll()")
    @PostMapping(
            path = OAuthEndpoints.TOKEN_PATH,
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TokenResponse> token(
            @RequestParam(name = "grant_type", required = false) String grantType,
            @RequestParam(required = false) String code,
            @RequestParam(name = "redirect_uri", required = false) String redirectUri,
            @RequestParam(name = "client_id", required = false) String clientId,
            @RequestParam(name = "code_verifier", required = false) String codeVerifier,
            @RequestParam(name = "refresh_token", required = false) String refreshToken,
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String resource,
            HttpServletRequest request) {
        rateLimits.checkToken(request);
        TokenResponse response =
                tokens.token(
                        new TokenRequest(
                                grantType,
                                code,
                                redirectUri,
                                clientId(clientId, request),
                                codeVerifier,
                                refreshToken,
                                scope,
                                resource));

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.PRAGMA, "no-cache")
                .body(response);
    }

    @Operation(
            summary = "Revoke a refresh or access token (RFC 7009)",
            description =
                    "Revokes the whole grant the token belongs to, if it was issued to the client."
                            + " Answers 200 for unknown tokens too.")
    @ApiResponse(responseCode = "200", description = "Revoked or unknown")
    @ApiResponse(
            responseCode = "429",
            description = "temporarily_unavailable (rate limited)",
            content = @Content(schema = @Schema(implementation = OAuthErrorResponse.class)))
    @PreAuthorize("permitAll()")
    @PostMapping(
            path = OAuthEndpoints.REVOKE_PATH,
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Void> revoke(
            @RequestParam(required = false) String token,
            @RequestParam(name = "token_type_hint", required = false) String tokenTypeHint,
            @RequestParam(name = "client_id", required = false) String clientId,
            HttpServletRequest request) {
        rateLimits.checkToken(request);
        tokens.revoke(token, clientId(clientId, request));

        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).build();
    }

    /** The client id from the body, or the user name of HTTP Basic credentials. */
    static String clientId(String parameter, HttpServletRequest request) {
        if (parameter != null && !parameter.isBlank()) {
            return parameter;
        }

        String header = request.getHeader(HttpHeaders.AUTHORIZATION);

        if (header == null || !header.regionMatches(true, 0, BASIC, 0, BASIC.length())) {
            return null;
        }

        try {
            String decoded =
                    new String(
                            Base64.getDecoder().decode(header.substring(BASIC.length()).trim()),
                            StandardCharsets.UTF_8);
            int colon = decoded.indexOf(':');
            String user = colon < 0 ? decoded : decoded.substring(0, colon);

            return user.isBlank() ? null : UriUtils.decode(user, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    /** OAuth errors in the OAuth format (RFC 6749 section 5.2). */
    @ExceptionHandler(OAuthException.class)
    public ResponseEntity<OAuthErrorResponse> oauthError(OAuthException exception) {
        return OAuthProtocolErrors.response(exception);
    }
}
