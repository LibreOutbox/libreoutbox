// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.config;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.web.ApiPaths;
import java.net.URI;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Public URLs of the embedded authorization server and of the protected resource it issues tokens
 * for. Clients compare the issuer literally (RFC 9207), so it never ends with a slash.
 */
@Component
public class OAuthEndpoints {
    /** Paths below {@link ApiPaths#API} of the OAuth protocol endpoints. */
    public static final String AUTHORIZE = "/oauth/authorize";

    public static final String TOKEN = "/oauth/token";
    public static final String REVOKE = "/oauth/revoke";

    /** Authorization server metadata (RFC 8414) for an issuer without a path. */
    public static final String METADATA = ApiPaths.WELL_KNOWN + "/oauth-authorization-server";

    private final String issuer;
    private final String mcpResource;

    public OAuthEndpoints(OAuthProperties oauth, LibreOutboxProperties properties) {
        String base = stripTrailingSlash(properties.publicUrl());
        this.issuer =
                oauth.issuer() == null || oauth.issuer().isBlank()
                        ? base
                        : stripTrailingSlash(oauth.issuer());
        this.mcpResource = base + ApiPaths.MCP;
    }

    public String issuer() {
        return issuer;
    }

    /** The canonical URI of the MCP server: the only resource tokens are issued for. */
    public String mcpResource() {
        return mcpResource;
    }

    public String url(String apiPath) {
        return issuer + ApiPaths.API + apiPath;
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
