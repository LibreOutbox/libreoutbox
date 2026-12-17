// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.config;

import com.libreoutbox.common.web.ApiPaths;
import com.libreoutbox.mcp.config.McpResource;
import java.net.URI;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Public URLs of the embedded authorization server and of the protected resource it issues tokens
 * for. The authorization server lives below the MCP URL ({@link McpResource#uri()}), like the MCP
 * endpoint: its endpoints are {@code <MCP URL>/oauth/...} and its issuer defaults to the MCP URL,
 * so a host serving only MCP needs nothing else. Clients compare the issuer literally (RFC 9207),
 * so it never ends with a slash.
 */
@Component
public class OAuthEndpoints {
    /** The OAuth protocol endpoints, relative to the MCP URL. */
    public static final String AUTHORIZE = "/oauth/authorize";

    public static final String TOKEN = "/oauth/token";
    public static final String REVOKE = "/oauth/revoke";

    /** Where the endpoints are served. */
    public static final String AUTHORIZE_PATH = ApiPaths.MCP + AUTHORIZE;

    public static final String TOKEN_PATH = ApiPaths.MCP + TOKEN;
    public static final String REVOKE_PATH = ApiPaths.MCP + REVOKE;

    /** Authorization server metadata (RFC 8414), relative to an origin. */
    public static final String METADATA = ApiPaths.WELL_KNOWN + "/oauth-authorization-server";

    /** The metadata below {@link ApiPaths#MCP}, for a host that maps its paths there. */
    public static final String MCP_METADATA_PATH = ApiPaths.MCP + METADATA;

    /** The metadata of an issuer ending in {@code /mcp} (path insertion, RFC 8414 section 3.1). */
    public static final String INSERTED_METADATA_PATH = METADATA + ApiPaths.MCP;

    private final String issuer;
    private final String mcpResource;

    public OAuthEndpoints(OAuthProperties oauth, McpResource resource) {
        this.mcpResource = resource.uri();
        this.issuer =
                oauth.issuer() == null || oauth.issuer().isBlank()
                        ? mcpResource
                        : stripTrailingSlash(oauth.issuer());
    }

    public String issuer() {
        return issuer;
    }

    /**
     * The canonical URI of the MCP server ({@link McpResource#uri()}): the only resource tokens are
     * issued for.
     */
    public String mcpResource() {
        return mcpResource;
    }

    /** The public URL of an endpoint, such as {@code url(TOKEN)}. */
    public String url(String endpoint) {
        return mcpResource + endpoint;
    }

    /**
     * Whether a resource indicator (RFC 8707) names the MCP server. Scheme and host are compared
     * case-insensitively and a trailing slash is ignored, as the MCP specification recommends.
     */
    public boolean isMcpResource(String resource) {
        return canonical(resource).equals(canonical(mcpResource));
    }

    private static String canonical(String value) {
        try {
            URI uri = URI.create(value.trim());

            if (uri.getScheme() == null || uri.getHost() == null || uri.getFragment() != null) {
                return "";
            }

            String path = uri.getRawPath() == null ? "" : stripTrailingSlash(uri.getRawPath());
            String port = uri.getPort() < 0 ? "" : ":" + uri.getPort();
            String query = uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery();

            return uri.getScheme().toLowerCase(Locale.ROOT)
                    + "://"
                    + uri.getHost().toLowerCase(Locale.ROOT)
                    + port
                    + path
                    + query;
        } catch (IllegalArgumentException exception) {
            return "";
        }
    }

    private static String stripTrailingSlash(String value) {
        return value.replaceAll("/+$", "");
    }
}
