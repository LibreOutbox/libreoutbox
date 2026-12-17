// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.config;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.web.ApiPaths;
import java.net.URI;
import org.springframework.stereotype.Component;

/**
 * The MCP server as an OAuth protected resource (RFC 9728): its canonical URI, which access tokens
 * must name as their audience, and the URL of its protected resource metadata. The URI is {@code
 * libreoutbox.mcp.url}, or {@code libreoutbox.public-url} followed by {@code /mcp} when that is
 * empty.
 */
@Component
public class McpResource {
    /** Protected resource metadata (RFC 9728), relative to an origin. */
    public static final String METADATA = ApiPaths.WELL_KNOWN + "/oauth-protected-resource";

    /** The metadata below {@link ApiPaths#MCP}, for a host that maps its paths there. */
    public static final String MCP_METADATA_PATH = ApiPaths.MCP + METADATA;

    /** The metadata of an MCP URL ending in {@code /mcp} (path insertion, RFC 9728 section 3.1). */
    public static final String INSERTED_METADATA_PATH = METADATA + ApiPaths.MCP;

    private final String uri;
    private final String metadataUrl;

    public McpResource(LibreOutboxProperties properties, McpProperties mcp) {
        if (McpProperties.isSet(mcp.url())) {
            this.uri = stripTrailingSlash(mcp.url().strip());
            this.metadataUrl = pathInsertedMetadataUrl(uri);
        } else {
            String base = stripTrailingSlash(properties.publicUrl());
            this.uri = base + ApiPaths.MCP;
            this.metadataUrl = base + METADATA + ApiPaths.MCP;
        }
    }

    /**
     * The canonical URI of the MCP server, for example {@code https://api.example.com/mcp} or
     * {@code https://mcp.example.com}.
     */
    public String uri() {
        return uri;
    }

    /**
     * The protected resource metadata URL: the well-known path inserted between the origin and the
     * path of {@link #uri()} (RFC 9728 section 3.1).
     */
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

    /** The URL has no query or fragment ({@link McpProperties#url()} is validated). */
    private static String pathInsertedMetadataUrl(String resource) {
        String path = URI.create(resource).getRawPath();
        String origin = resource.substring(0, resource.length() - path.length());

        return origin + METADATA + path;
    }

    private static String stripTrailingSlash(String value) {
        return value.replaceAll("/+$", "");
    }
}
