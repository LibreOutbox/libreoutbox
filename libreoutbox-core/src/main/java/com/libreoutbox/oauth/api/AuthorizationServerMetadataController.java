// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api;

import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.oauth.api.dto.AuthorizationServerMetadataResponse;
import com.libreoutbox.oauth.config.OAuthEndpoints;
import com.libreoutbox.oauth.engine.Pkce;
import com.libreoutbox.oauth.model.OAuthScopes;
import com.libreoutbox.oauth.service.TokenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Duration;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Discovery document of the embedded authorization server (RFC 8414), served where clients derive
 * it from the issuer: {@code /mcp/.well-known/oauth-authorization-server} for a host that maps its
 * paths below {@code /mcp}, and {@code /.well-known/oauth-authorization-server/mcp} (and, for
 * clients that only probe the root, {@code /.well-known/oauth-authorization-server}) when MCP
 * shares the API's host. Clients identify themselves only with client ID metadata documents, so the
 * metadata advertises {@code client_id_metadata_document_supported} and no {@code
 * registration_endpoint}. Access tokens are opaque and signed by nobody, so there is no {@code
 * jwks_uri} (optional in RFC 8414). A plain {@code @Controller}, so the central {@code /api} prefix
 * (for {@code @RestController}s) does not apply to the well-known path.
 */
@Tag(name = "OAuth authorization server")
@Controller
@ResponseBody
@ConditionalOnNodeRole(NodeRole.API)
@ConditionalOnBooleanProperty(name = "libreoutbox.oauth.enabled", matchIfMissing = true)
@RequiredArgsConstructor
public class AuthorizationServerMetadataController {
    private static final CacheControl CACHE =
            CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic();

    private final OAuthEndpoints endpoints;

    @Operation(summary = "Authorization server metadata (RFC 8414)")
    @ApiResponse(responseCode = "200", description = "The metadata")
    @PreAuthorize("permitAll()")
    // Below /mcp for a host that maps its paths there (an issuer without a path), at the
    // path-inserted location of an issuer ending in /mcp, and at the root for clients that only
    // probe it.
    @GetMapping(
            path = {
                OAuthEndpoints.MCP_METADATA_PATH,
                OAuthEndpoints.INSERTED_METADATA_PATH,
                OAuthEndpoints.METADATA
            },
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AuthorizationServerMetadataResponse> metadata() {
        return ResponseEntity.ok().cacheControl(CACHE).body(document());
    }

    AuthorizationServerMetadataResponse document() {
        return new AuthorizationServerMetadataResponse(
                endpoints.issuer(),
                endpoints.url(OAuthEndpoints.AUTHORIZE),
                endpoints.url(OAuthEndpoints.TOKEN),
                endpoints.url(OAuthEndpoints.REVOKE),
                OAuthScopes.supportedValues(),
                List.of("code"),
                List.of("query"),
                List.of(TokenService.AUTHORIZATION_CODE, TokenService.REFRESH_TOKEN),
                List.of("none"),
                List.of("none"),
                List.of(Pkce.S256),
                true,
                true);
    }
}
