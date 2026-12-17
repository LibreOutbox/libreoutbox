// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api;

import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.web.ApiPaths;
import com.libreoutbox.mcp.api.dto.ProtectedResourceMetadataResponse;
import com.libreoutbox.mcp.config.McpProperties;
import com.libreoutbox.mcp.config.McpResource;
import com.libreoutbox.spi.oauth.AccessTokenResolver;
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
 * Protected resource metadata of the MCP server (RFC 9728), which MCP clients read to find the
 * authorization server, and the OpenAI apps domain verification token: below {@code /mcp} for a
 * host that maps its paths there, and at the root when MCP shares the API's host (a plain
 * {@code @Controller}, so the central {@code /api} prefix does not apply). Scopes are every
 * permission that can be delegated; the consent screen lets the user grant fewer.
 */
@Tag(name = "MCP")
@Controller
@ResponseBody
@ConditionalOnNodeRole(NodeRole.API)
@ConditionalOnBooleanProperty(name = "libreoutbox.mcp.enabled", matchIfMissing = true)
@RequiredArgsConstructor
public class ProtectedResourceMetadataController {
    private static final CacheControl CACHE =
            CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic();

    /** Domain verification of the OpenAI apps platform (ChatGPT connector directory). */
    public static final String OPENAI_APPS_CHALLENGE =
            ApiPaths.WELL_KNOWN + "/openai-apps-challenge";

    /** The token below {@link ApiPaths#MCP}, for a host that maps its paths there. */
    public static final String MCP_OPENAI_APPS_CHALLENGE = ApiPaths.MCP + OPENAI_APPS_CHALLENGE;

    private final McpResource resource;
    private final McpProperties properties;
    private final AccessTokenResolver tokens;

    @Operation(summary = "Protected resource metadata of the MCP endpoint (RFC 9728)")
    @ApiResponse(responseCode = "200", description = "The metadata")
    @PreAuthorize("permitAll()")
    @GetMapping(
            path = {
                McpResource.MCP_METADATA_PATH,
                McpResource.INSERTED_METADATA_PATH,
                McpResource.METADATA
            },
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ProtectedResourceMetadataResponse> metadata() {
        return ResponseEntity.ok()
                .cacheControl(CACHE)
                .body(
                        new ProtectedResourceMetadataResponse(
                                resource.uri(),
                                tokens.authorizationServers(),
                                Permission.delegable().stream().map(Permission::value).toList(),
                                List.of("header"),
                                properties.title(),
                                blankToNull(properties.documentationUrl()),
                                blankToNull(properties.privacyPolicyUrl()),
                                blankToNull(properties.termsOfServiceUrl())));
    }

    @Operation(
            summary = "OpenAI apps domain verification token",
            description =
                    "The token configured in libreoutbox.mcp.openai-apps-challenge, as plain text,"
                            + " so the OpenAI platform can verify the domain of the MCP server.")
    @ApiResponse(responseCode = "200", description = "The token")
    @ApiResponse(responseCode = "404", description = "No token is configured")
    @PreAuthorize("permitAll()")
    @GetMapping(
            path = {MCP_OPENAI_APPS_CHALLENGE, OPENAI_APPS_CHALLENGE},
            produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> openaiAppsChallenge() {
        if (!McpProperties.isSet(properties.openaiAppsChallenge())) {
            return ResponseEntity.notFound().build();
        }

        return ResponseEntity.ok()
                .cacheControl(CACHE)
                .contentType(MediaType.TEXT_PLAIN)
                .body(properties.openaiAppsChallenge().strip());
    }

    private static String blankToNull(String value) {
        return McpProperties.isSet(value) ? value : null;
    }
}
