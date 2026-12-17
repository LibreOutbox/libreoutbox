// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.support.Bodies;
import com.libreoutbox.support.IntegrationTest;
import com.libreoutbox.support.OAuthClientFlow;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The complete MCP client journey: discovery, a client ID metadata document client, authorization
 * with PKCE, consent, token, MCP initialize, tools/list, tools/call, refresh with rotation and
 * revocation.
 */
class McpOAuthFlowIntegrationTest extends IntegrationTest {

    @Test
    void given_installation_when_discoveryDocumentsAreRead_then_theyDescribeServerAndResource()
            throws Exception {
        // GIVEN
        api.setup("owner@example.com");

        // WHEN
        var resource = mvc.perform(get("/.well-known/oauth-protected-resource/mcp"));
        var server = mvc.perform(get("/.well-known/oauth-authorization-server/mcp"));

        // THEN
        resource.andExpect(status().isOk())
                .andExpect(jsonPath("$.resource").value(OAuthClientFlow.RESOURCE))
                .andExpect(jsonPath("$.authorization_servers[0]").value(OAuthClientFlow.RESOURCE))
                .andExpect(jsonPath("$.scopes_supported").value(hasItem("contacts:read")))
                .andExpect(jsonPath("$.resource_name").value("LibreOutbox"))
                .andExpect(jsonPath("$.resource_policy_uri").doesNotExist());
        server.andExpect(status().isOk())
                .andExpect(jsonPath("$.issuer").value(OAuthClientFlow.RESOURCE))
                .andExpect(
                        jsonPath("$.authorization_endpoint")
                                .value("http://localhost:3000/mcp/oauth/authorize"))
                .andExpect(jsonPath("$.registration_endpoint").doesNotExist())
                .andExpect(jsonPath("$.code_challenge_methods_supported[0]").value("S256"))
                .andExpect(jsonPath("$.token_endpoint_auth_methods_supported[0]").value("none"))
                .andExpect(jsonPath("$.authorization_response_iss_parameter_supported").value(true))
                .andExpect(jsonPath("$.client_id_metadata_document_supported").value(true))
                .andExpect(jsonPath("$.jwks_uri").doesNotExist());
        mvc.perform(get("/.well-known/openai-apps-challenge")).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/.well-known/oauth-protected-resource",
                "/.well-known/oauth-protected-resource/mcp",
                "/mcp/.well-known/oauth-protected-resource",
                "/.well-known/oauth-authorization-server",
                "/.well-known/oauth-authorization-server/mcp",
                "/mcp/.well-known/oauth-authorization-server"
            })
    void given_installation_when_discoveryDocumentIsReadAtAnyLocation_then_servedWithoutCredentials(
            String path) throws Exception {
        // GIVEN
        api.setup("owner@example.com");

        // WHEN
        var result = mvc.perform(get(path));

        // THEN
        result.andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/oauth/authorize", "/api/oauth/token", "/api/oauth/revoke"})
    void given_formerOAuthPath_when_requested_then_notServed(String path) throws Exception {
        // GIVEN
        api.setup("owner@example.com");

        // WHEN
        var result = mvc.perform(get(path));

        // THEN
        assertThat(result.andReturn().getResponse().getStatus()).isIn(401, 403, 404);
    }

    @Test
    void given_registeredClient_when_userAuthorizes_then_consentRedirectCarriesCodeStateAndIssuer()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        String clientId = oauth.metadataDocumentClient();
        var authorization =
                oauth.authorize(clientId, "contacts:read contacts:write offline_access");
        String handle = oauth.handle(authorization);

        // WHEN
        var details =
                mvc.perform(
                        owner.inWorkspace(null)
                                .get("/api/v1/oauth/authorization-requests/{handle}", handle));
        var decision = oauth.decide(owner, handle, owner.workspaceId(), List.of("contacts:read"));

        // THEN
        authorization
                .andExpect(status().isFound())
                .andExpect(
                        header().string(
                                        "Location",
                                        startsWith(
                                                "http://localhost:3000/oauth/consent?request=loar_")));
        details.andExpect(status().isOk())
                .andExpect(jsonPath("$.client.name").value("Test client"))
                .andExpect(
                        jsonPath("$.client.logoUri").value("https://client.example.com/logo.png"))
                .andExpect(jsonPath("$.redirectHost").value("client.example.com"))
                .andExpect(jsonPath("$.scopeGroups.length()").value(1))
                .andExpect(jsonPath("$.scopeGroups[0].key").value("contacts"))
                .andExpect(jsonPath("$.scopeGroups[0].label").value("Contacts and suppressions"))
                .andExpect(jsonPath("$.scopeGroups[0].scopes.length()").value(2))
                .andExpect(jsonPath("$.workspaces[0].role").value("OWNER"))
                .andExpect(jsonPath("$.workspaces[0].granted").value(false))
                .andExpect(jsonPath("$.workspaces[0].grantableScopes.length()").value(2))
                .andExpect(jsonPath("$.existingConnection").doesNotExist());
        String redirect = (String) Bodies.read(decision).get("redirectUri");
        assertThat(redirect).startsWith(OAuthClientFlow.REDIRECT_URI + "?code=loac_");
        assertThat(OAuthClientFlow.query(redirect, "state")).isEqualTo("state-1");
        assertThat(OAuthClientFlow.query(redirect, "iss"))
                .isEqualTo("http%3A%2F%2Flocalhost%3A3000%2Fmcp");
    }

    @Test
    void given_code_when_exchangedAndUsedForMcp_then_initializeListAndCallWork() throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        Map<String, Object> tokens =
                oauth.connect(owner, "contacts:read", "contacts:write", "workspace:read");
        String accessToken = (String) tokens.get("access_token");

        // WHEN
        var initialize =
                oauth.mcp(
                        accessToken,
                        "initialize",
                        Map.of(
                                "protocolVersion", "2025-11-25",
                                "capabilities", Map.of(),
                                "clientInfo", Map.of("name", "test", "version", "1")));
        var tools = oauth.mcp(accessToken, "tools/list", Map.of());
        Map<String, Object> workspaces = oauth.callTool(accessToken, "list_workspaces", Map.of());
        Map<String, Object> created =
                oauth.callTool(
                        accessToken,
                        "create_contact",
                        owner.workspaceId(),
                        Map.of("contact", Map.of("email", "ada@example.com")));
        Map<String, Object> listed =
                oauth.callTool(accessToken, "list_contacts", owner.workspaceId(), Map.of());

        // THEN
        assertThat(tokens.get("token_type")).isEqualTo("Bearer");
        assertThat((String) tokens.get("refresh_token")).startsWith("lort_");
        assertThat(accessToken).startsWith("loat_").hasSize(48);
        assertThat(tokens.get("scope")).isEqualTo("contacts:read contacts:write workspace:read");
        initialize
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.serverInfo.name").value("libreoutbox"))
                .andExpect(jsonPath("$.result.serverInfo.title").value("LibreOutbox"))
                .andExpect(jsonPath("$.result.serverInfo.version").isNotEmpty())
                .andExpect(jsonPath("$.result.instructions").value(startsWith("LibreOutbox")));
        tools.andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.result.tools[*].name")
                                .value(hasItem("confirm_campaign_launch")))
                .andExpect(jsonPath("$.result.tools[0].title").isNotEmpty())
                .andExpect(jsonPath("$.result.tools[0].annotations.readOnlyHint").isBoolean())
                .andExpect(jsonPath("$.result.tools[0].outputSchema.type").value("object"));
        assertThat(workspaces.get("isError")).isEqualTo(false);
        assertThat(workspaces.toString())
                .contains(owner.workspaceId().toString())
                .contains("OWNER")
                .contains("contacts:write");
        assertThat(created.get("isError")).isEqualTo(false);
        assertThat(listed.toString()).contains("ada@example.com");
    }

    @Test
    void given_refreshToken_when_refreshedTwice_then_tokensRotateAndReuseRevokesTheGrant()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        Map<String, Object> tokens = oauth.connect(owner, "contacts:read");
        String clientId = (String) tokens.get("client_id");
        String first = (String) tokens.get("refresh_token");

        // WHEN
        Map<String, Object> refreshed = Bodies.read(oauth.refresh(clientId, first));
        var reuse = oauth.refresh(clientId, first);

        // THEN
        assertThat(refreshed.get("refresh_token")).isNotEqualTo(first);
        reuse.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_grant"));
        oauth.refresh(clientId, (String) refreshed.get("refresh_token"))
                .andExpect(jsonPath("$.error").value("invalid_grant"));
        oauth.mcp((String) refreshed.get("access_token"), "tools/list", Map.of())
                .andExpect(status().isUnauthorized());
    }

    @Test
    void given_accessToken_when_revoked_then_mcpAnswers401WithChallenge() throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        Map<String, Object> tokens = oauth.connect(owner, "contacts:read");
        String accessToken = (String) tokens.get("access_token");

        // WHEN
        var revocation =
                oauth.revoke(
                        (String) tokens.get("client_id"), (String) tokens.get("refresh_token"));

        // THEN
        revocation.andExpect(status().isOk());
        oauth.mcp(accessToken, "tools/list", Map.of())
                .andExpect(status().isUnauthorized())
                .andExpect(
                        header().string(
                                        "WWW-Authenticate",
                                        startsWith("Bearer error=\"invalid_token\"")));
    }

    @Test
    void given_accessToken_when_itselfRevoked_then_grantEndsAndRefreshTokenStopsWorking()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        Map<String, Object> tokens = oauth.connect(owner, "contacts:read");
        String accessToken = (String) tokens.get("access_token");
        String clientId = (String) tokens.get("client_id");

        // WHEN
        var revocation = oauth.revoke(clientId, accessToken);

        // THEN
        revocation.andExpect(status().isOk());
        oauth.mcp(accessToken, "tools/list", Map.of()).andExpect(status().isUnauthorized());
        oauth.refresh(clientId, (String) tokens.get("refresh_token"))
                .andExpect(jsonPath("$.error").value("invalid_grant"));
    }

    @Test
    void given_noCredentials_when_callingMcp_then_401PointsToResourceMetadata() throws Exception {
        // GIVEN
        api.setup("owner@example.com");

        // WHEN
        var result = oauth.mcp(null, "tools/list", Map.of());

        // THEN
        result.andExpect(status().isUnauthorized())
                .andExpect(
                        header().string(
                                        "WWW-Authenticate",
                                        "Bearer resource_metadata=\"http://localhost:3000/.well-known/oauth-protected-resource/mcp\""));
    }
}
