// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** OAuth 2.0 protected resource metadata of the MCP server (RFC 9728). */
@Schema(description = "Protected resource metadata (RFC 9728)")
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProtectedResourceMetadataResponse(
        @Schema(
                        description = "Canonical URI of the MCP server; tokens must name it",
                        example = "https://api.example.com/mcp")
                String resource,
        @JsonProperty("authorization_servers") List<String> authorizationServers,
        @JsonProperty("scopes_supported") List<String> scopesSupported,
        @JsonProperty("bearer_methods_supported") List<String> bearerMethodsSupported,
        @JsonProperty("resource_name") String resourceName,
        @Schema(description = "User documentation of the connector, when configured")
                @JsonProperty("resource_documentation")
                @Nullable String resourceDocumentation,
        @Schema(description = "Privacy policy of the installation, when configured")
                @JsonProperty("resource_policy_uri")
                @Nullable String resourcePolicyUri,
        @Schema(description = "Terms of service of the installation, when configured")
                @JsonProperty("resource_tos_uri")
                @Nullable String resourceTosUri) {}
