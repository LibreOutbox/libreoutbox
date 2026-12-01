// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import com.libreoutbox.support.IntegrationTest;
import com.libreoutbox.support.OAuthClientFlow;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * One MCP connection using several workspaces: consent for several workspaces, a repeated consent
 * replacing them, list_workspaces, and the per-call check of the workspace, the membership and the
 * current role.
 */
class McpMultiWorkspaceIntegrationTest extends IntegrationTest {

    @Test
    @SuppressWarnings("unchecked")
    void given_connectionWithTwoWorkspaces_when_listingWorkspaces_then_bothWithRoleAndPermissions()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        var editor = people.join(owner, "editor@example.com", "VIEWER");
        UUID own = workspace(editor, "Editor's own");
        workspace(editor, "Not connected");
        String accessToken =
                (String)
                        oauth.connect(
                                        editor,
                                        List.of(owner.workspaceId(), own),
                                        "contacts:read",
                                        "contacts:write")
                                .get("access_token");

        // WHEN
        Map<String, Object> result = oauth.callTool(accessToken, "list_workspaces", Map.of());

        // THEN
        assertThat(result.get("isError")).isEqualTo(false);
        List<Map<String, Object>> items =
                (List<Map<String, Object>>)
                        ((Map<String, Object>) result.get("structuredContent")).get("items");
        assertThat(items).extracting(w -> w.get("name")).containsExactly("Acme", "Editor's own");
        assertThat(items.get(0).get("role")).isEqualTo("VIEWER");
        assertThat((List<String>) items.get(0).get("permissions")).containsExactly("contacts:read");
        assertThat(items.get(1).get("role")).isEqualTo("OWNER");
        assertThat((List<String>) items.get(1).get("permissions"))
                .containsExactly("contacts:read", "contacts:write");
    }

    @Test
    void given_scopeOnlyOneWorkspaceRoleAllows_when_callingInEach_then_roleOfThatWorkspaceApplies()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        var viewer = people.join(owner, "viewer@example.com", "VIEWER");
        UUID own = workspace(viewer, "Viewer's own");
        String accessToken =
                (String)
                        oauth.connect(
                                        viewer,
                                        List.of(owner.workspaceId(), own),
                                        "contacts:read",
                                        "contacts:write")
                                .get("access_token");
        Map<String, Object> contact = Map.of("contact", Map.of("email", "a@example.com"));

        // WHEN
        Map<String, Object> asViewer =
                oauth.callTool(accessToken, "create_contact", owner.workspaceId(), contact);
        Map<String, Object> asOwner = oauth.callTool(accessToken, "create_contact", own, contact);

        // THEN
        assertThat(asViewer.get("isError")).isEqualTo(true);
        assertThat(asViewer.toString()).contains("FORBIDDEN");
        assertThat(asOwner.get("isError")).isEqualTo(false);
    }

    @Test
    void given_connection_when_callingWithoutOrWithMalformedWorkspace_then_workspaceIsNotAllowed()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        String accessToken = (String) oauth.connect(owner, "contacts:read").get("access_token");

        // WHEN
        Map<String, Object> missing = oauth.callTool(accessToken, "list_contacts", Map.of());
        Map<String, Object> malformed =
                oauth.callTool(accessToken, "list_contacts", Map.of("workspaceId", "nope"));

        // THEN
        assertThat(missing.get("isError")).isEqualTo(true);
        assertThat(malformed.get("isError")).isEqualTo(true);
    }

    @Test
    void given_existingConnection_when_userConsentsAgain_then_theConnectionIsReplacedNotDuplicated()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        UUID second = workspace(owner, "Second");
        String clientId = oauth.metadataDocumentClient();
        String firstToken =
                (String)
                        oauth.connect(
                                        owner,
                                        clientId,
                                        List.of(owner.workspaceId()),
                                        "contacts:read")
                                .get("access_token");
        String handle = oauth.handle(oauth.authorize(clientId, "contacts:read"));

        // WHEN
        var details =
                mvc.perform(
                        owner.inWorkspace(null)
                                .get("/api/v1/oauth/authorization-requests/{handle}", handle));
        String code = oauth.approve(owner, handle, List.of(second), List.of("contacts:read"));
        oauth.exchange(clientId, code, OAuthClientFlow.VERIFIER).andExpect(status().isOk());

        // THEN
        details.andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.existingConnection.workspaceIds[0]")
                                .value(owner.workspaceId().toString()))
                .andExpect(jsonPath("$.existingConnection.scopes[0]").value("contacts:read"))
                .andExpect(jsonPath("$.workspaces[?(@.name == 'Acme')].granted").value(true))
                .andExpect(jsonPath("$.workspaces[?(@.name == 'Second')].granted").value(false));
        mvc.perform(owner.inWorkspace(null).get("/api/v1/auth/me/oauth-grants"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].workspaces.length()").value(1))
                .andExpect(jsonPath("$.items[0].workspaces[0].name").value("Second"));
        assertThat(
                        oauth.callTool(firstToken, "list_contacts", owner.workspaceId(), Map.of())
                                .toString())
                .contains("WORKSPACE_NOT_ALLOWED");
        assertThat(oauth.callTool(firstToken, "list_contacts", second, Map.of()).get("isError"))
                .isEqualTo(false);
    }

    @Test
    void given_workspaceOfAnotherUser_when_approving_then_rejectedAsNotAMember() throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        UUID foreign = workspace(people.join(owner, "other@example.com", "VIEWER"), "Foreign");
        String handle =
                oauth.handle(oauth.authorize(oauth.metadataDocumentClient(), "contacts:read"));

        // WHEN
        var foreignWorkspace =
                oauth.decide(
                        owner,
                        handle,
                        List.of(owner.workspaceId(), foreign),
                        List.of("contacts:read"));
        var none = oauth.decide(owner, handle, List.of(), List.of("contacts:read"));

        // THEN
        foreignWorkspace
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("workspaceIds"))
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_A_MEMBER"));
        none.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].code").value("REQUIRED"));
    }

    @Test
    void given_userLeftOneOfTwoWorkspaces_when_listingAndCalling_then_onlyTheOtherIsUsable()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        var editor = people.join(owner, "editor@example.com", "EDITOR");
        UUID own = workspace(editor, "Editor's own");
        String accessToken =
                (String)
                        oauth.connect(editor, List.of(owner.workspaceId(), own), "contacts:read")
                                .get("access_token");
        mvc.perform(
                editor.inWorkspace(owner.workspaceId())
                        .delete(
                                "/api/v1/workspaces/{id}/members/{userId}",
                                owner.workspaceId(),
                                userId(editor)));

        // WHEN
        Map<String, Object> workspaces = oauth.callTool(accessToken, "list_workspaces", Map.of());
        Map<String, Object> left =
                oauth.callTool(accessToken, "list_contacts", owner.workspaceId(), Map.of());
        Map<String, Object> kept = oauth.callTool(accessToken, "list_contacts", own, Map.of());

        // THEN
        assertThat(workspaces.toString())
                .doesNotContain(owner.workspaceId().toString())
                .contains(own.toString());
        assertThat(left.toString()).contains("WORKSPACE_NOT_ALLOWED");
        assertThat(kept.get("isError")).isEqualTo(false);
    }

    private UUID workspace(Api.Session user, String name) throws Exception {
        return Bodies.id(
                mvc.perform(
                        user.inWorkspace(null)
                                .post("/api/v1/workspaces")
                                .content(Bodies.json("name", name))));
    }

    @SuppressWarnings("unchecked")
    private UUID userId(Api.Session user) throws Exception {
        Map<String, Object> me =
                Bodies.read(mvc.perform(user.inWorkspace(null).get("/api/v1/auth/me")));

        return UUID.fromString((String) ((Map<String, Object>) me.get("user")).get("id"));
    }
}
