// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.config;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.web.ApiPaths;
import org.springframework.stereotype.Component;

/**
 * The MCP server as an OAuth protected resource (RFC 9728): its canonical URI, which access tokens
 * must name as their audience, and the URL of its protected resource metadata.
 */
@Component
public class McpResource {
    /** Protected resource metadata path for the MCP endpoint (path insertion, RFC 9728 3.1). */
    public static final String METADATA_PATH =
            ApiPaths.WELL_KNOWN + "/oauth-protected-resource" + ApiPaths.MCP;

    /** Protected resource metadata at the root, for clients that probe it. */
    public static final String ROOT_METADATA_PATH =
            ApiPaths.WELL_KNOWN + "/oauth-protected-resource";

    private final String uri;
    private final String metadataUrl;

    public McpResource(LibreOutboxProperties properties) {
        String base = properties.publicUrl().replaceAll("/+$", "");
        this.uri = base + ApiPaths.MCP;
        this.metadataUrl = base + METADATA_PATH;
    }

    /** The canonical URI of the MCP server, for example {@code https://api.example.com/mcp}. */
    public String uri() {
        return uri;
    }

    public String metadataUrl() {
        return metadataUrl;
    }

    /** {@code WWW-Authenticate} value of a 401 (RFC 6750 section 3, RFC 9728 section 5.1). */
    public String unauthorizedChallenge(boolean tokenPresented) {
        return tokenPresented
                ? "Bearer error=\"invalid_token\", error_description=\"The access token is"
                        + " invalid, expired or revoked\", resource_metadata=\""
                        + metadataUrl
                        + "\""
                : "Bearer resource_metadata=\"" + metadataUrl + "\"";
    }

    /** {@code WWW-Authenticate} value of a 403 asking for more scopes (step-up authorization). */
    public String insufficientScopeChallenge(String scopes) {
        return "Bearer error=\"insufficient_scope\", scope=\""
                + scopes
                + "\", resource_metadata=\""
                + metadataUrl
                + "\", error_description=\"The client needs more permissions for this tool\"";
    }
}
