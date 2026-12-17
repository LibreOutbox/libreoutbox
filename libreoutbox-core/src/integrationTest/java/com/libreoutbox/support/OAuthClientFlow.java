// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.mcp.config.McpResource;
import com.libreoutbox.oauth.entity.OAuthClient;
import com.libreoutbox.oauth.repository.OAuthClientRepository;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Drives the OAuth authorization code flow with PKCE against the embedded authorization server the
 * way an MCP client (and the dashboard's consent page) does, and calls the MCP endpoint.
 */
@Component
@RequiredArgsConstructor
public class OAuthClientFlow {
    public static final String REDIRECT_URI = "https://client.example.com/callback";

    /**
     * The MCP resource of the default test settings; {@link McpResource} has the configured one.
     */
    public static final String RESOURCE = "http://localhost:3000/mcp";

    public static final String VERIFIER = "verifier-0123456789-0123456789-0123456789-abcdefgh";

    private final MockMvc mvc;
    private final OAuthClientRepository clients;
    private final McpResource resource;
    private final Clock clock;

    /**
     * A client identified by a client ID metadata document, stored as if its document had just been
     * fetched on a consent screen (so no fetch happens); returns its client id.
     */
    public String metadataDocumentClient() {
        String clientId = "https://client.example.com/oauth/" + UUID.randomUUID() + ".json";
        OAuthClient client = new OAuthClient(clientId);
        client.setClientName("Test client");
        client.setLogoUri("https://client.example.com/logo.png");
        client.setRedirectUriList(List.of(REDIRECT_URI));
        client.setMetadataFetchedAt(clock.instant());
        clients.save(client);

        return clientId;
    }

    /** The authorization request with PKCE S256; answers a redirect. */
    public ResultActions authorize(String clientId, String scope) throws Exception {
        return mvc.perform(
                get("/mcp/oauth/authorize")
                        .param("response_type", "code")
                        .param("client_id", clientId)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("scope", scope)
                        .param("state", "state-1")
                        .param("code_challenge", challenge(VERIFIER))
                        .param("code_challenge_method", "S256")
                        .param("resource", resource.uri()));
    }

    /** The request handle from the redirect to the consent page. */
    public String handle(ResultActions authorization) {
        return query(location(authorization), "request");
    }

    /** Approves on the consent screen; returns the authorization code. */
    public String approve(Api.Session user, String handle, UUID workspaceId, List<String> scopes)
            throws Exception {
        return approve(user, handle, List.of(workspaceId), scopes);
    }

    /** Approves several workspaces on the consent screen; returns the authorization code. */
    public String approve(
            Api.Session user, String handle, List<UUID> workspaceIds, List<String> scopes)
            throws Exception {
        String redirect =
                (String) Bodies.read(decide(user, handle, workspaceIds, scopes)).get("redirectUri");

        return query(redirect, "code");
    }

    public ResultActions decide(
            Api.Session user, String handle, UUID workspaceId, List<String> scopes)
            throws Exception {
        return decide(user, handle, List.of(workspaceId), scopes);
    }

    public ResultActions decide(
            Api.Session user, String handle, List<UUID> workspaceIds, List<String> scopes)
            throws Exception {
        return mvc.perform(
                user.inWorkspace(null)
                        .post("/api/v1/oauth/authorization-requests/{handle}/decision", handle)
                        .content(
                                Bodies.json(
                                        "approve",
                                        true,
                                        "workspaceIds",
                                        workspaceIds,
                                        "scopes",
                                        scopes)));
    }

    /** Runs the whole flow for the user's current workspace and returns the token response. */
    public Map<String, Object> connect(Api.Session user, String... scopes) throws Exception {
        return connect(user, List.of(user.workspaceId()), scopes);
    }

    /** Runs the whole flow for the given workspaces and returns the token response. */
    public Map<String, Object> connect(Api.Session user, List<UUID> workspaceIds, String... scopes)
            throws Exception {
        return connect(user, metadataDocumentClient(), workspaceIds, scopes);
    }

    /** Runs the whole flow for a known client and returns the token response. */
    public Map<String, Object> connect(
            Api.Session user, String clientId, List<UUID> workspaceIds, String... scopes)
            throws Exception {
        String handle = handle(authorize(clientId, String.join(" ", scopes)));
        String code = approve(user, handle, workspaceIds, List.of(scopes));

        Map<String, Object> tokens = Bodies.read(exchange(clientId, code, VERIFIER));
        tokens.put("client_id", clientId);

        return tokens;
    }

    public ResultActions exchange(String clientId, String code, String verifier) throws Exception {
        return mvc.perform(
                post("/mcp/oauth/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "authorization_code")
                        .param("code", code)
                        .param("redirect_uri", REDIRECT_URI)
                        .param("client_id", clientId)
                        .param("code_verifier", verifier)
                        .param("resource", resource.uri()));
    }

    public ResultActions refresh(String clientId, String refreshToken) throws Exception {
        return mvc.perform(
                post("/mcp/oauth/token")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("grant_type", "refresh_token")
                        .param("refresh_token", refreshToken)
                        .param("client_id", clientId)
                        .param("resource", resource.uri()));
    }

    public ResultActions revoke(String clientId, String token) throws Exception {
        return mvc.perform(
                post("/mcp/oauth/revoke")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("token", token)
                        .param("client_id", clientId));
    }

    /** A JSON-RPC request to the MCP endpoint. */
    public ResultActions mcp(String bearer, String method, Map<String, Object> params)
            throws Exception {
        return mvc.perform(mcpRequest(bearer, method, params));
    }

    public MockHttpServletRequestBuilder mcpRequest(
            String bearer, String method, Map<String, Object> params) {
        MockHttpServletRequestBuilder request =
                post("/mcp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                        .header("MCP-Protocol-Version", "2025-11-25")
                        .content(
                                Json.write(
                                        Map.of(
                                                "jsonrpc", "2.0", "id", 1, "method", method,
                                                "params", params)));

        return bearer == null
                ? request
                : request.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
    }

    /** Calls a workspace-scoped tool and returns the JSON-RPC result object. */
    public Map<String, Object> callTool(
            String bearer, String tool, UUID workspaceId, Map<String, Object> arguments)
            throws Exception {
        Map<String, Object> withWorkspace = new LinkedHashMap<>(arguments);
        withWorkspace.put("workspaceId", workspaceId.toString());

        return callTool(bearer, tool, withWorkspace);
    }

    /** Calls a tool and returns the JSON-RPC result object. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> callTool(String bearer, String tool, Map<String, Object> arguments)
            throws Exception {
        Map<String, Object> response =
                Bodies.read(
                        mcp(bearer, "tools/call", Map.of("name", tool, "arguments", arguments)));

        return (Map<String, Object>) response.get("result");
    }

    public static String location(ResultActions result) {
        return result.andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
    }

    public static String query(String uri, String name) {
        return UriComponentsBuilder.fromUri(URI.create(uri))
                .build()
                .getQueryParams()
                .getFirst(name);
    }

    public static String challenge(String verifier) {
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest(verifier.getBytes(StandardCharsets.US_ASCII));

            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
