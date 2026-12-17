// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.support.IntegrationTest;
import com.libreoutbox.support.OAuthClientFlow;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * MCP on its own host ({@code libreoutbox.mcp.url} without a path), whose reverse proxy prefixes
 * every path with {@code /mcp}: the requests below use the paths the proxy forwards, so {@code
 * https://mcp.example.com/.well-known/oauth-protected-resource} arrives as {@code
 * /mcp/.well-known/oauth-protected-resource}.
 */
@TestPropertySource(properties = "libreoutbox.mcp.url=https://mcp.example.com/")
class McpOwnHostIntegrationTest extends IntegrationTest {
    private static final String MCP_URL = "https://mcp.example.com";

    @Test
    void given_mcpUrl_when_discoveryDocumentsAreRead_then_theyNameTheMcpHost() throws Exception {
        // GIVEN
        api.setup("owner@example.com");

        // WHEN
        var resource = mvc.perform(get("/mcp/.well-known/oauth-protected-resource"));
        var server = mvc.perform(get("/mcp/.well-known/oauth-authorization-server"));

        // THEN
        resource.andExpect(status().isOk())
                .andExpect(jsonPath("$.resource").value(MCP_URL))
                .andExpect(jsonPath("$.authorization_servers[0]").value(MCP_URL));
        server.andExpect(status().isOk())
                .andExpect(jsonPath("$.issuer").value(MCP_URL))
                .andExpect(jsonPath("$.authorization_endpoint").value(MCP_URL + "/oauth/authorize"))
                .andExpect(jsonPath("$.token_endpoint").value(MCP_URL + "/oauth/token"))
                .andExpect(jsonPath("$.revocation_endpoint").value(MCP_URL + "/oauth/revoke"));
    }

    @Test
    void given_mcpUrl_when_calledWithoutToken_then_challengeNamesMetadataOfMcpHost()
            throws Exception {
        // GIVEN
        api.setup("owner@example.com");

        // WHEN
        var result = oauth.mcp(null, "tools/list", Map.of());

        // THEN
        result.andExpect(status().isUnauthorized())
                .andExpect(
                        header().string(
                                        "WWW-Authenticate",
                                        "Bearer resource_metadata=\""
                                                + MCP_URL
                                                + "/.well-known/oauth-protected-resource\""));
    }

    @Test
    void given_mcpUrl_when_clientConnects_then_toolsRunWithTokenForMcpHost() throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        Map<String, Object> tokens = oauth.connect(owner, "contacts:read");

        // WHEN
        Map<String, Object> workspaces =
                oauth.callTool((String) tokens.get("access_token"), "list_workspaces", Map.of());

        // THEN
        assertThat(workspaces.get("isError")).isNotEqualTo(true);
        assertThat(workspaces.toString()).contains(owner.workspaceId().toString());
    }

    @Test
    void given_mcpUrl_when_authorizingForPublicUrlResource_then_invalidTarget() throws Exception {
        // GIVEN
        api.setup("owner@example.com");
        String clientId = oauth.metadataDocumentClient();

        // WHEN
        var result =
                mvc.perform(
                        get("/mcp/oauth/authorize")
                                .param("response_type", "code")
                                .param("client_id", clientId)
                                .param("redirect_uri", OAuthClientFlow.REDIRECT_URI)
                                .param(
                                        "code_challenge",
                                        OAuthClientFlow.challenge(OAuthClientFlow.VERIFIER))
                                .param("code_challenge_method", "S256")
                                .param("resource", OAuthClientFlow.RESOURCE));

        // THEN
        assertThat(OAuthClientFlow.query(OAuthClientFlow.location(result), "error"))
                .isEqualTo("invalid_target");
    }
}
