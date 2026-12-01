// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces;

import static com.libreoutbox.support.Csrf.csrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class WorkspaceIntegrationTest extends IntegrationTest {

    @Test
    void given_user_when_createWorkspace_then_userIsOwnerOfBothWorkspaces() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        var result =
                mvc.perform(
                        owner.post("/api/v1/workspaces")
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "name",
                                                        "Second",
                                                        "timezone",
                                                        "Europe/Sofia"))));

        // THEN
        result.andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("OWNER"))
                .andExpect(jsonPath("$.timezone").value("Europe/Sofia"))
                .andExpect(jsonPath("$.slug").value("second"));
        mvc.perform(owner.get("/api/v1/workspaces")).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void given_invalidTimezone_when_createWorkspace_then_validationError() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        var result =
                mvc.perform(
                        owner.post("/api/v1/workspaces")
                                .content(
                                        Json.write(
                                                Map.of("name", "X", "timezone", "Mars/Olympus"))));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("timezone"));
    }

    @Test
    void given_invitedEditor_when_registeringThroughInvitation_then_editorCanReadButNotManage()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        Api.Session editor = people.join(owner, "editor@example.com", "EDITOR");

        // THEN
        mvc.perform(editor.get("/api/v1/workspaces/{id}", owner.workspaceId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("EDITOR"));
        mvc.perform(
                        editor.patch("/api/v1/workspaces/{id}", owner.workspaceId())
                                .content(Json.write(Map.of("name", "Hacked"))))
                .andExpect(status().isForbidden());
        mvc.perform(editor.get("/api/v1/workspaces/{id}/invitations", owner.workspaceId()))
                .andExpect(status().isForbidden());
    }

    @Test
    void given_owner_when_changeMemberRole_then_roleIsUpdated() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        people.join(owner, "viewer@example.com", "VIEWER");
        String viewerId = memberId(owner, "viewer@example.com");

        // WHEN
        var result =
                mvc.perform(
                        owner.patch(
                                        "/api/v1/workspaces/{id}/members/{userId}",
                                        owner.workspaceId(),
                                        viewerId)
                                .content(Json.write(Map.of("role", "ADMIN"))));

        // THEN
        result.andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN"));
    }

    @Test
    void given_admin_when_promotingSomeoneToOwner_then_forbidden() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Api.Session admin = people.join(owner, "admin@example.com", "ADMIN");
        people.join(owner, "viewer@example.com", "VIEWER");
        String viewerId = memberId(owner, "viewer@example.com");

        // WHEN
        var result =
                mvc.perform(
                        admin.patch(
                                        "/api/v1/workspaces/{id}/members/{userId}",
                                        owner.workspaceId(),
                                        viewerId)
                                .content(Json.write(Map.of("role", "OWNER"))));

        // THEN
        result.andExpect(status().isForbidden());
    }

    @Test
    void given_lastOwner_when_leaving_then_conflict() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String ownerId = memberId(owner, "owner@example.com");

        // WHEN
        var result =
                mvc.perform(
                        owner.delete(
                                "/api/v1/workspaces/{id}/members/{userId}",
                                owner.workspaceId(),
                                ownerId));

        // THEN
        result.andExpect(status().isConflict());
    }

    @Test
    void given_invitation_when_created_then_linkPointsToDashboardAndAnyoneWithTokenCanLookItUp()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        String response =
                mvc.perform(
                                owner.post(
                                                "/api/v1/workspaces/{id}/invitations",
                                                owner.workspaceId())
                                        .content(
                                                Json.write(
                                                        Map.of(
                                                                "email",
                                                                "Invited@Example.com",
                                                                "role",
                                                                "EDITOR"))))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        // THEN
        String acceptUrl = (String) Json.readMap(response).get("acceptUrl");
        assertThat(acceptUrl).startsWith("http://localhost:3000/invitations/accept?token=");
        String token = acceptUrl.split("token=", -1)[1];
        mvc.perform(
                        post("/api/v1/invitations/lookup")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(Json.write(Map.of("token", token))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("invited@example.com"))
                .andExpect(jsonPath("$.role").value("EDITOR"))
                .andExpect(jsonPath("$.workspaceName").isString())
                .andExpect(jsonPath("$.expiresAt").exists());
        mvc.perform(
                        post("/api/v1/invitations/lookup")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(Json.write(Map.of("token", "unknown-token"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void given_revokedInvitation_when_lookedUp_then_notFound() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> created =
                Json.readMap(
                        mvc.perform(
                                        owner.post(
                                                        "/api/v1/workspaces/{id}/invitations",
                                                        owner.workspaceId())
                                                .content(
                                                        Json.write(
                                                                Map.of(
                                                                        "email",
                                                                        "invited@example.com",
                                                                        "role",
                                                                        "VIEWER"))))
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        String token = ((String) created.get("acceptUrl")).split("token=", -1)[1];
        Object invitationId = ((Map<?, ?>) created.get("invitation")).get("id");
        mvc.perform(
                owner.delete(
                        "/api/v1/workspaces/{id}/invitations/{invitationId}",
                        owner.workspaceId(),
                        invitationId));

        // WHEN
        // THEN
        mvc.perform(
                        post("/api/v1/invitations/lookup")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(Json.write(Map.of("token", token))))
                .andExpect(status().isNotFound());
    }

    @Test
    void given_invitationForAnotherEmail_when_accepting_then_forbidden() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String response =
                mvc.perform(
                                owner.post(
                                                "/api/v1/workspaces/{id}/invitations",
                                                owner.workspaceId())
                                        .content(
                                                Json.write(
                                                        Map.of(
                                                                "email",
                                                                "invited@example.com",
                                                                "role",
                                                                "EDITOR"))))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String token = ((String) Json.readMap(response).get("acceptUrl")).split("token=", -1)[1];
        Api.Session other = people.join(owner, "other@example.com", "VIEWER");

        // WHEN
        var result =
                mvc.perform(
                        other.post("/api/v1/invitations/accept")
                                .content(Json.write(Map.of("token", token))));

        // THEN
        result.andExpect(status().isForbidden());
    }

    @Test
    void given_memberOfOneWorkspace_when_addressingAnotherWorkspace_then_forbidden()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Api.Session viewer = people.join(owner, "viewer@example.com", "VIEWER");
        String created =
                mvc.perform(
                                owner.post("/api/v1/workspaces")
                                        .content(Json.write(Map.of("name", "Private"))))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        UUID privateWorkspace = UUID.fromString((String) Json.readMap(created).get("id"));

        // WHEN
        var byPath = mvc.perform(viewer.get("/api/v1/workspaces/{id}", privateWorkspace));
        var byHeader =
                mvc.perform(viewer.inWorkspace(privateWorkspace).get("/api/v1/audit-events"));

        // THEN
        byPath.andExpect(status().isForbidden());
        byHeader.andExpect(status().isForbidden());
    }

    @Test
    void given_owner_when_deleteWorkspace_then_itDisappearsForMembers() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        mvc.perform(owner.delete("/api/v1/workspaces/{id}", owner.workspaceId()))
                .andExpect(status().isNoContent());

        // THEN
        mvc.perform(owner.inWorkspace(null).get("/api/v1/workspaces"))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(owner.get("/api/v1/workspaces/{id}", owner.workspaceId()))
                .andExpect(status().isForbidden());
    }

    @SuppressWarnings("unchecked")
    private String memberId(Api.Session owner, String email) throws Exception {
        String body =
                mvc.perform(owner.get("/api/v1/workspaces/{id}/members", owner.workspaceId()))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        List<?> members = (List<?>) Json.readMap(body).get("items");

        return members.stream()
                .map(member -> (Map<String, Object>) member)
                .filter(member -> email.equals(member.get("email")))
                .map(member -> (String) member.get("userId"))
                .findFirst()
                .orElseThrow();
    }
}
