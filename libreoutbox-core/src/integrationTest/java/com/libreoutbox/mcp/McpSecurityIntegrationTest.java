// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.oauth.repository.OAuthGrantRepository;
import com.libreoutbox.oauth.service.AccessTokenService;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import com.libreoutbox.support.IntegrationTest;
import com.libreoutbox.support.OAuthClientFlow;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;

/** Security properties of the authorization server and the MCP endpoint. */
class McpSecurityIntegrationTest extends IntegrationTest {
    @Autowired private AccessTokenService accessTokens;
    @Autowired private OAuthGrantRepository grants;

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"plain"})
    void given_missingOrPlainPkce_when_authorizing_then_clientGetsInvalidRequest(String method)
            throws Exception {
        // GIVEN
        api.setup("owner@example.com");
        String clientId = oauth.metadataDocumentClient();
        var request =
                get("/mcp/oauth/authorize")
                        .param("response_type", "code")
                        .param("client_id", clientId)
                        .param("redirect_uri", OAuthClientFlow.REDIRECT_URI)
                        .param("state", "s")
                        .param(
                                "code_challenge",
                                OAuthClientFlow.challenge(OAuthClientFlow.VERIFIER));

        if (method != null) {
            request.param("code_challenge_method", method);
        }

        // WHEN
        var result = mvc.perform(request);

        // THEN
        result.andExpect(status().isFound());
        String location = OAuthClientFlow.location(result);
        assertThat(location).startsWith(OAuthClientFlow.REDIRECT_URI);
        assertThat(OAuthClientFlow.query(location, "error")).isEqualTo("invalid_request");
        assertThat(OAuthClientFlow.query(location, "state")).isEqualTo("s");
    }

    @Test
    void given_unregisteredRedirectUri_when_authorizing_then_browserNeverGoesThere()
            throws Exception {
        // GIVEN
        api.setup("owner@example.com");
        String clientId = oauth.metadataDocumentClient();

        // WHEN
        var result =
                mvc.perform(
                        get("/mcp/oauth/authorize")
                                .param("response_type", "code")
                                .param("client_id", clientId)
                                .param("redirect_uri", "https://attacker.example.net/cb")
                                .param(
                                        "code_challenge",
                                        OAuthClientFlow.challenge(OAuthClientFlow.VERIFIER))
                                .param("code_challenge_method", "S256"));

        // THEN
        result.andExpect(status().isFound())
                .andExpect(
                        header().string(
                                        "Location",
                                        "http://localhost:3000/oauth/consent?error=invalid_redirect_uri"));
    }

    @Test
    void given_otherResource_when_authorizing_then_invalidTarget() throws Exception {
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
                                .param("resource", "https://other.example.com/mcp"));

        // THEN
        assertThat(OAuthClientFlow.query(OAuthClientFlow.location(result), "error"))
                .isEqualTo("invalid_target");
    }

    @Test
    void given_wrongVerifierOrReusedCode_when_exchanging_then_invalidGrant() throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        String clientId = oauth.metadataDocumentClient();
        String code =
                oauth.approve(
                        owner,
                        oauth.handle(oauth.authorize(clientId, "contacts:read")),
                        owner.workspaceId(),
                        List.of("contacts:read"));

        // WHEN
        var wrongVerifier = oauth.exchange(clientId, code, "x".repeat(50));
        var valid = oauth.exchange(clientId, code, OAuthClientFlow.VERIFIER);
        var reused = oauth.exchange(clientId, code, OAuthClientFlow.VERIFIER);

        // THEN
        wrongVerifier
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_grant"));
        valid.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
        reused.andExpect(jsonPath("$.error").value("invalid_grant"));
        oauth.mcp((String) Bodies.read(valid).get("access_token"), "tools/list", Map.of())
                .andExpect(status().isUnauthorized());
    }

    @Test
    void given_tokenForAnotherAudience_when_callingMcp_then_401WithChallenge() throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        Map<String, Object> tokens = oauth.connect(owner, "contacts:read");
        UUID grantId = grants.findAll().getFirst().getId();
        String forged =
                accessTokens.issue(grantId, "https://other.example.com/mcp", Set.of()).value();

        // WHEN
        var result = oauth.mcp(forged, "tools/list", Map.of());

        // THEN
        result.andExpect(status().isUnauthorized())
                .andExpect(
                        header().string(
                                        "WWW-Authenticate",
                                        startsWith("Bearer error=\"invalid_token\"")))
                .andExpect(
                        header().string(
                                        "WWW-Authenticate",
                                        containsString(
                                                "resource_metadata=\"http://localhost:3000/.well-known/oauth-protected-resource/mcp\"")));
        oauth.mcp("garbage", "tools/list", Map.of()).andExpect(status().isUnauthorized());
        mvc.perform(
                        get("/api/v1/contacts")
                                .header(
                                        HttpHeaders.AUTHORIZATION,
                                        "Bearer " + tokens.get("access_token")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void given_readOnlyToken_when_callingWriteTool_then_403InsufficientScope() throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        String accessToken = (String) oauth.connect(owner, "contacts:read").get("access_token");

        // WHEN
        var result =
                oauth.mcp(
                        accessToken,
                        "tools/call",
                        Map.of(
                                "name",
                                "create_contact",
                                "arguments",
                                Map.of(
                                        "workspaceId",
                                        owner.workspaceId().toString(),
                                        "contact",
                                        Map.of("email", "a@example.com"))));

        // THEN
        result.andExpect(status().isForbidden())
                .andExpect(
                        header().string(
                                        "WWW-Authenticate",
                                        startsWith(
                                                "Bearer error=\"insufficient_scope\", scope=\"contacts:write\"")));
    }

    @Test
    void given_roleLoweredAfterGrant_when_callingWriteTool_then_toolIsForbidden() throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        var editor = people.join(owner, "editor@example.com", "EDITOR");
        String accessToken =
                (String)
                        oauth.connect(editor, "contacts:read", "contacts:write")
                                .get("access_token");
        UUID editorId = memberId(owner, "editor@example.com");
        mvc.perform(
                owner.patch(
                                "/api/v1/workspaces/{id}/members/{userId}",
                                owner.workspaceId(),
                                editorId)
                        .content(Json.write(Map.of("role", "VIEWER"))));

        // WHEN
        Map<String, Object> result =
                oauth.callTool(
                        accessToken,
                        "create_contact",
                        owner.workspaceId(),
                        Map.of("contact", Map.of("email", "a@example.com")));

        // THEN
        assertThat(result.get("isError")).isEqualTo(true);
        assertThat(result.toString()).contains("FORBIDDEN").contains("contacts:write");
        assertThat(
                        oauth.callTool(accessToken, "list_contacts", owner.workspaceId(), Map.of())
                                .get("isError"))
                .isEqualTo(false);
    }

    @Test
    void given_memberRemoved_when_callingTool_then_workspaceIsNotAllowed() throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        var editor = people.join(owner, "editor@example.com", "EDITOR");
        Map<String, Object> tokens = oauth.connect(editor, "contacts:read");
        String accessToken = (String) tokens.get("access_token");

        // WHEN
        mvc.perform(
                owner.delete(
                        "/api/v1/workspaces/{id}/members/{userId}",
                        owner.workspaceId(),
                        memberId(owner, "editor@example.com")));

        // THEN
        Map<String, Object> result =
                oauth.callTool(accessToken, "list_contacts", owner.workspaceId(), Map.of());
        assertThat(result.get("isError")).isEqualTo(true);
        assertThat(result.toString()).contains("WORKSPACE_NOT_ALLOWED");
        oauth.refresh((String) tokens.get("client_id"), (String) tokens.get("refresh_token"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_grant"));
    }

    @Test
    void given_viewer_when_grantingWriteScope_then_rejected() throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        var viewer = people.join(owner, "viewer@example.com", "VIEWER");
        String clientId = oauth.metadataDocumentClient();
        String handle = oauth.handle(oauth.authorize(clientId, "contacts:read contacts:write"));

        // WHEN
        var result = oauth.decide(viewer, handle, owner.workspaceId(), List.of("contacts:write"));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_GRANTABLE"));
    }

    @Test
    void given_tokenOfWorkspaceA_when_addressingWorkspaceB_then_refused() throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        String accessToken = (String) oauth.connect(owner, "contacts:read").get("access_token");
        UUID otherWorkspace =
                Bodies.id(
                        mvc.perform(
                                owner.inWorkspace(null)
                                        .post("/api/v1/workspaces")
                                        .content(Bodies.json("name", "Other"))));
        UUID foreignContact =
                Bodies.id(
                        mvc.perform(
                                owner.inWorkspace(otherWorkspace)
                                        .post("/api/v1/contacts")
                                        .content(Bodies.json("email", "b@example.com"))));

        // WHEN
        var header =
                mvc.perform(
                        oauth.mcpRequest(accessToken, "tools/list", Map.of())
                                .header("X-Workspace-Id", otherWorkspace.toString()));
        Map<String, Object> notGranted =
                oauth.callTool(
                        accessToken,
                        "get_contact",
                        otherWorkspace,
                        Map.of("contactId", foreignContact.toString()));
        Map<String, Object> unknown =
                oauth.callTool(
                        accessToken,
                        "get_contact",
                        UUID.randomUUID(),
                        Map.of("contactId", foreignContact.toString()));
        Map<String, Object> foreign =
                oauth.callTool(
                        accessToken,
                        "get_contact",
                        owner.workspaceId(),
                        Map.of("contactId", foreignContact.toString()));

        // THEN
        header.andExpect(status().isForbidden());
        assertThat(notGranted.get("isError")).isEqualTo(true);
        assertThat(notGranted.get("structuredContent")).isEqualTo(unknown.get("structuredContent"));
        assertThat(notGranted.toString()).contains("WORKSPACE_NOT_ALLOWED");
        assertThat(foreign.get("isError")).isEqualTo(true);
        assertThat(foreign.toString()).contains("NOT_FOUND");
    }

    @Test
    void given_apiKey_when_callingMcp_then_rejectedWithOAuthChallenge() throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        String key = api.apiKey(owner, "contacts:read");

        // WHEN
        var result = oauth.mcp(key, "tools/list", Map.of());

        // THEN
        result.andExpect(status().isUnauthorized())
                .andExpect(
                        header().string(
                                        "WWW-Authenticate",
                                        startsWith("Bearer error=\"invalid_token\"")))
                .andExpect(
                        header().string(
                                        "WWW-Authenticate",
                                        containsString(
                                                "resource_metadata=\"http://localhost:3000/.well-known/oauth-protected-resource/mcp\"")));
        mvc.perform(Api.keyGet(key, "/api/v1/contacts")).andExpect(status().isOk());
    }

    @Test
    void given_sessionCookie_when_callingMcp_then_cookieIsIgnored() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        var result =
                mvc.perform(oauth.mcpRequest(null, "tools/list", Map.of()).cookie(owner.cookie()));

        // THEN
        result.andExpect(status().isUnauthorized());
    }

    @Test
    void given_argumentsOutsideTheInputSchema_when_calling_then_schemaErrorResultIsReturned()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        String accessToken = (String) oauth.connect(owner, "contacts:read").get("access_token");

        // WHEN
        Map<String, Object> result =
                oauth.callTool(
                        accessToken, "list_contacts", owner.workspaceId(), Map.of("size", 1000));

        // THEN
        assertThat(result.get("isError")).isEqualTo(true);
        assertThat(result.toString()).contains("input validation failed").contains("/size");
    }

    @Test
    void given_schemaValidButInvalidArguments_when_calling_then_validationErrorIsReturned()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        String accessToken = (String) oauth.connect(owner, "contacts:read").get("access_token");

        // WHEN
        Map<String, Object> result =
                oauth.callTool(
                        accessToken,
                        "find_contact",
                        owner.workspaceId(),
                        Map.of("email", "a@example.com", "externalId", "crm-1"));

        // THEN
        assertThat(result.get("isError")).isEqualTo(true);
        assertThat(result.toString()).contains("VALIDATION_FAILED").contains("exactly one");
    }

    @SuppressWarnings("unchecked")
    private UUID memberId(Api.Session owner, String email) throws Exception {
        String body =
                mvc.perform(owner.get("/api/v1/workspaces/{id}/members", owner.workspaceId()))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        List<Map<String, Object>> members =
                (List<Map<String, Object>>) Json.readMap(body).get("items");

        return members.stream()
                .filter(m -> email.equals(m.get("email")))
                .map(m -> UUID.fromString((String) m.get("userId")))
                .findFirst()
                .orElseThrow();
    }
}
