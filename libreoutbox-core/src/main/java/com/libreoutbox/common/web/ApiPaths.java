// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.web;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The HTTP path layout. Public API endpoints (including the unsubscribe and tracking links sent in
 * email) live under {@link #API}, the MCP server at {@link #MCP} and the OAuth discovery documents
 * under {@link #WELL_KNOWN}; operational endpoints (health, metrics, OpenAPI, Swagger UI) live
 * under {@link #INTERNAL} and are meant for the internal network only, so a reverse proxy exposes
 * the public surface with three path rules.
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

    /** OAuth discovery documents (RFC 8414, RFC 9728), served at the root as the RFCs require. */
    public static final String WELL_KNOWN = "/.well-known";

    private ApiPaths() {}

    /** Whether the request addresses the MCP endpoint. */
    public static boolean isMcp(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());

        return path.equals(MCP) || path.startsWith(MCP + "/");
    }

    /** The full path of an API endpoint, for example {@code api("/v1/setup")}. */
    public static String api(String path) {
        return API + path;
    }
}
