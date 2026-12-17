// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.web;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The HTTP path layout. Public API endpoints (including the unsubscribe and tracking links sent in
 * email) live under {@link #API}. Everything MCP clients use lives under {@link #MCP}: the MCP
 * endpoint itself, the embedded OAuth authorization server ({@link #MCP_OAUTH}) and the discovery
 * documents ({@link #MCP_WELL_KNOWN}), so MCP can be served from its own host by mapping that
 * host's paths below {@link #MCP}. The discovery documents are also served below {@link
 * #WELL_KNOWN} at the root, where clients look for them when MCP shares the API's host. Operational
 * endpoints (health, metrics, OpenAPI, Swagger UI) live under {@link #INTERNAL} and are meant for
 * the internal network only.
 */
public final class ApiPaths {
    /** Prefix added to every LibreOutbox controller; controllers map only {@code /v1/...}. */
    public static final String API = "/api";

    /** Prefix of actuator, OpenAPI and Swagger UI endpoints. */
    public static final String INTERNAL = "/internal";

    /**
     * The MCP endpoint (streamable HTTP), outside {@link #API} so the server URL users paste into
     * their MCP client is short; also the OAuth protected resource of MCP clients.
     */
    public static final String MCP = "/mcp";

    /** OAuth discovery documents (RFC 8414, RFC 9728) at the root, as the RFCs locate them. */
    public static final String WELL_KNOWN = "/.well-known";

    /** The embedded OAuth authorization server's endpoints. */
    public static final String MCP_OAUTH = MCP + "/oauth";

    /**
     * The discovery documents of the MCP area, for a host that maps its paths below {@link #MCP}.
     */
    public static final String MCP_WELL_KNOWN = MCP + WELL_KNOWN;

    private ApiPaths() {}

    /**
     * Whether the request addresses the MCP endpoint, which only OAuth access tokens authenticate.
     * The OAuth endpoints and discovery documents below it are not part of the endpoint.
     */
    public static boolean isMcp(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());

        return path.equals(MCP)
                || (path.startsWith(MCP + "/")
                        && !path.startsWith(MCP_OAUTH + "/")
                        && !path.startsWith(MCP_WELL_KNOWN + "/"));
    }

    /** The full path of an API endpoint, for example {@code api("/v1/setup")}. */
    public static String api(String path) {
        return API + path;
    }
}
