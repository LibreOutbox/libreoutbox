// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import com.libreoutbox.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The dashboard's management of connections: users manage the workspaces of their own connections;
 * workspace administrators remove their workspace from one connection, from every connection of a
 * client or from all connections, without touching the users' other workspaces.
 */
class OAuthGrantManagementIntegrationTest extends IntegrationTest {

    @Test
    void given_connectionWithTwoWorkspaces_when_ownerRemovesTheirWorkspace_then_otherStaysUsable()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        var editor = people.join(owner, "editor@example.com", "EDITOR");
        UUID own = workspace(editor, "Editor's own");
        String accessToken =
                (String)
                        oauth.connect(editor, List.of(owner.workspaceId(), own), "contacts:read")
                                .get("access_token");
        String grantId = firstId(mvc.perform(owner.get("/api/v1/oauth/grants")));
        var adminView = mvc.perform(owner.get("/api/v1/oauth/grants/{id}", grantId));

        // WHEN
        var removed = mvc.perform(owner.delete("/api/v1/oauth/grants/{id}", grantId));

        // THEN
        adminView
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value("editor@example.com"))
                .andExpect(jsonPath("$.workspaces.length()").value(1))
                .andExpect(jsonPath("$.workspaces[0].id").value(owner.workspaceId().toString()))
                .andExpect(jsonPath("$.workspaces[0].name").value("Acme"));
        removed.andExpect(status().isOk())
                .andExpect(jsonPath("$.connections").value(1))
                .andExpect(jsonPath("$.revoked").value(0));
        assertThat(
                        oauth.callTool(accessToken, "list_contacts", owner.workspaceId(), Map.of())
                                .get("isError"))
                .isEqualTo(true);
        assertThat(oauth.callTool(accessToken, "list_contacts", own, Map.of()).get("isError"))
                .isEqualTo(false);
        mvc.perform(owner.get("/api/v1/oauth/grants/{id}", grantId))
                .andExpect(status().isNotFound());
        mvc.perform(editor.inWorkspace(null).get("/api/v1/auth/me/oauth-grants"))
                .andExpect(jsonPath("$.items[0].workspaces.length()").value(1))
                .andExpect(jsonPath("$.items[0].workspaces[0].id").value(own.toString()));
        mvc.perform(owner.get("/api/v1/audit-events"))
                .andExpect(jsonPath("$.items[*].action").value(hasItem("oauth.client.authorized")))
                .andExpect(
                        jsonPath("$.items[*].action")
                                .value(hasItem("oauth.grant.workspace_removed")));
    }

    @Test
    void given_connectionWithOnlyTheWorkspace_when_adminRemovesIt_then_connectionIsRevoked()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        Map<String, Object> tokens = oauth.connect(owner, "contacts:read");
        String grantId = firstId(mvc.perform(owner.get("/api/v1/oauth/grants")));

        // WHEN
        var removed = mvc.perform(owner.delete("/api/v1/oauth/grants/{id}", grantId));

        // THEN
        removed.andExpect(status().isOk()).andExpect(jsonPath("$.revoked").value(1));
        oauth.mcp((String) tokens.get("access_token"), "tools/list", Map.of())
                .andExpect(status().isUnauthorized());
        mvc.perform(owner.inWorkspace(null).get("/api/v1/auth/me/oauth-grants"))
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    @SuppressWarnings("unchecked")
    void given_twoUsersOfAClient_when_adminDisconnectsTheClient_then_onlyThisWorkspaceIsRemoved()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        var editor = people.join(owner, "editor@example.com", "EDITOR");
        UUID own = workspace(editor, "Editor's own");
        String clientId = oauth.metadataDocumentClient();
        oauth.connect(owner, clientId, List.of(owner.workspaceId()), "contacts:read");
        String editorToken =
                (String)
                        oauth.connect(
                                        editor,
                                        clientId,
                                        List.of(owner.workspaceId(), own),
                                        "contacts:read")
                                .get("access_token");
        String clients =
                mvc.perform(owner.get("/api/v1/oauth/clients"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        Map<String, Object> client =
                (Map<String, Object>)
                        ((List<Map<String, Object>>) Json.read(clients, List.class))
                                .getFirst()
                                .get("client");

        // WHEN
        var disconnected =
                mvc.perform(owner.delete("/api/v1/oauth/clients/{id}", client.get("id")));

        // THEN
        disconnected
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connections").value(2))
                .andExpect(jsonPath("$.revoked").value(1));
        mvc.perform(owner.get("/api/v1/oauth/grants"))
                .andExpect(jsonPath("$.items.length()").value(0));
        assertThat(oauth.callTool(editorToken, "list_contacts", own, Map.of()).get("isError"))
                .isEqualTo(false);
        mvc.perform(owner.delete("/api/v1/oauth/clients/{id}", client.get("id")))
                .andExpect(status().isNotFound());
    }

    @Test
    void given_connections_when_adminRemovesTheWorkspaceFromAll_then_noneHasAccess()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        var editor = people.join(owner, "editor@example.com", "EDITOR");
        oauth.connect(owner, "contacts:read");
        oauth.connect(editor, "contacts:read");

        // WHEN
        var removed = mvc.perform(owner.delete("/api/v1/oauth/grants"));

        // THEN
        removed.andExpect(status().isOk())
                .andExpect(jsonPath("$.connections").value(2))
                .andExpect(jsonPath("$.revoked").value(2));
        mvc.perform(owner.get("/api/v1/oauth/grants"))
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(owner.delete("/api/v1/oauth/grants"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connections").value(0));
    }

    @Test
    void given_connectionWithAnotherWorkspace_when_adminRemovesTheWorkspaceFromAll_then_itStays()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        var editor = people.join(owner, "editor@example.com", "EDITOR");
        UUID own = workspace(editor, "Editor's own");
        oauth.connect(owner, "contacts:read");
        String editorToken =
                (String)
                        oauth.connect(editor, List.of(owner.workspaceId(), own), "contacts:read")
                                .get("access_token");

        // WHEN
        var removed = mvc.perform(owner.delete("/api/v1/oauth/grants"));

        // THEN
        removed.andExpect(status().isOk())
                .andExpect(jsonPath("$.connections").value(2))
                .andExpect(jsonPath("$.revoked").value(1));
        assertThat(oauth.callTool(editorToken, "list_contacts", own, Map.of()).get("isError"))
                .isEqualTo(false);
        assertThat(
                        oauth.callTool(editorToken, "list_contacts", owner.workspaceId(), Map.of())
                                .get("isError"))
                .isEqualTo(true);
    }

    @Test
    void given_ownConnection_when_userChangesItsWorkspaces_then_onlyMemberWorkspacesAreAccepted()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        UUID second = workspace(owner, "Second");
        UUID foreign = workspace(people.join(owner, "other@example.com", "VIEWER"), "Foreign");
        String accessToken = (String) oauth.connect(owner, "contacts:read").get("access_token");
        String grantId =
                firstId(mvc.perform(owner.inWorkspace(null).get("/api/v1/auth/me/oauth-grants")));

        // WHEN
        var replaced =
                mvc.perform(
                        owner.inWorkspace(null)
                                .put("/api/v1/auth/me/oauth-grants/{id}/workspaces", grantId)
                                .content(Bodies.json("workspaceIds", List.of(second))));
        var notMember =
                mvc.perform(
                        owner.inWorkspace(null)
                                .put("/api/v1/auth/me/oauth-grants/{id}/workspaces", grantId)
                                .content(Bodies.json("workspaceIds", List.of(foreign))));
        var empty =
                mvc.perform(
                        owner.inWorkspace(null)
                                .put("/api/v1/auth/me/oauth-grants/{id}/workspaces", grantId)
                                .content(Bodies.json("workspaceIds", List.of())));

        // THEN
        replaced.andExpect(status().isOk())
                .andExpect(jsonPath("$.workspaces.length()").value(1))
                .andExpect(jsonPath("$.workspaces[0].name").value("Second"));
        notMember
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_A_MEMBER"));
        empty.andExpect(status().isBadRequest());
        assertThat(
                        oauth.callTool(accessToken, "list_contacts", owner.workspaceId(), Map.of())
                                .toString())
                .contains("WORKSPACE_NOT_ALLOWED");
        assertThat(oauth.callTool(accessToken, "list_contacts", second, Map.of()).get("isError"))
                .isEqualTo(false);
        mvc.perform(owner.inWorkspace(second).get("/api/v1/audit-events"))
                .andExpect(
                        jsonPath("$.items[*].action")
                                .value(hasItem("oauth.grant.workspace_added")));
    }

    @Test
    void given_ownConnection_when_userRevokesIt_then_tokensStopWorkingEverywhere()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        UUID second = workspace(owner, "Second");
        Map<String, Object> tokens =
                oauth.connect(owner, List.of(owner.workspaceId(), second), "contacts:read");
        String grantId =
                firstId(mvc.perform(owner.inWorkspace(null).get("/api/v1/auth/me/oauth-grants")));

        // WHEN
        var revoked =
                mvc.perform(
                        owner.inWorkspace(null)
                                .delete("/api/v1/auth/me/oauth-grants/{id}", grantId));

        // THEN
        revoked.andExpect(status().isNoContent());
        oauth.mcp((String) tokens.get("access_token"), "tools/list", Map.of())
                .andExpect(status().isUnauthorized());
        mvc.perform(owner.inWorkspace(null).get("/api/v1/auth/me/oauth-grants/{id}", grantId))
                .andExpect(status().isNotFound());
        mvc.perform(owner.inWorkspace(second).get("/api/v1/audit-events"))
                .andExpect(jsonPath("$.items[*].action").value(hasItem("oauth.grant.revoked")));
    }

    @Test
    void given_otherUsersConnection_when_userManagesIt_then_notFound() throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        var editor = people.join(owner, "editor@example.com", "EDITOR");
        oauth.connect(owner, "contacts:read");
        String grantId =
                firstId(mvc.perform(owner.inWorkspace(null).get("/api/v1/auth/me/oauth-grants")));

        // WHEN
        var read =
                mvc.perform(
                        editor.inWorkspace(null).get("/api/v1/auth/me/oauth-grants/{id}", grantId));
        var update =
                mvc.perform(
                        editor.inWorkspace(null)
                                .put("/api/v1/auth/me/oauth-grants/{id}/workspaces", grantId)
                                .content(
                                        Bodies.json("workspaceIds", List.of(owner.workspaceId()))));
        var revoke =
                mvc.perform(
                        editor.inWorkspace(null)
                                .delete("/api/v1/auth/me/oauth-grants/{id}", grantId));

        // THEN
        read.andExpect(status().isNotFound());
        update.andExpect(status().isNotFound());
        revoke.andExpect(status().isNotFound());
    }

    @Test
    void given_editor_when_managingWorkspaceConnections_then_forbidden() throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        var editor = people.join(owner, "editor@example.com", "EDITOR");

        // WHEN
        var list = mvc.perform(editor.get("/api/v1/oauth/grants"));
        var removeAll = mvc.perform(editor.delete("/api/v1/oauth/grants"));

        // THEN
        list.andExpect(status().isForbidden());
        removeAll.andExpect(status().isForbidden());
    }

    private UUID workspace(Api.Session user, String name) throws Exception {
        return Bodies.id(
                mvc.perform(
                        user.inWorkspace(null)
                                .post("/api/v1/workspaces")
                                .content(Bodies.json("name", name))));
    }

    @SuppressWarnings("unchecked")
    private static String firstId(ResultActions result) throws Exception {
        return (String)
                ((List<Map<String, Object>>) Bodies.read(result).get("items")).getFirst().get("id");
    }
}
