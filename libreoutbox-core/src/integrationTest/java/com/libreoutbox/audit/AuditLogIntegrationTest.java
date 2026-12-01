// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audit;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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

class AuditLogIntegrationTest extends IntegrationTest {
    @Test
    void given_actionsOfUserAndApiKey_when_listingAuditLog_then_actorsAreReadable()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String key = api.apiKey(owner, "contacts:read", "contacts:write");
        UUID ada = contact(owner, "ada@example.com");
        UUID grace = contact(owner, "grace@example.com");
        mvc.perform(owner.delete("/api/v1/contacts/{id}", ada)).andExpect(status().isNoContent());
        mvc.perform(Api.withKey(delete("/api/v1/contacts/{id}", grace), key))
                .andExpect(status().isNoContent());

        // WHEN
        // THEN
        mvc.perform(owner.get("/api/v1/audit-events"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].action").value("contact.deleted"))
                .andExpect(jsonPath("$.items[0].actor.type").value("API_KEY"))
                .andExpect(jsonPath("$.items[0].actor.displayName").value("test"))
                .andExpect(jsonPath("$.items[0].actor.apiKeyPrefix").value(startsWith("lo_")))
                .andExpect(jsonPath("$.items[0].actor.email").doesNotExist())
                .andExpect(jsonPath("$.items[1].actor.type").value("USER"))
                .andExpect(jsonPath("$.items[1].actor.displayName").value("Owner"))
                .andExpect(jsonPath("$.items[1].actor.email").value("owner@example.com"))
                .andExpect(jsonPath("$.items[*].actorId").doesNotExist());
    }

    @Test
    void given_otherWorkspacesActions_when_listingAuditLog_then_theyAreNotShown() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Api.Session outsider = people.join(owner, "outsider@example.com", "ADMIN");
        UUID other =
                Bodies.id(
                        mvc.perform(
                                outsider.post("/api/v1/workspaces")
                                        .content(Json.write(Map.of("name", "Elsewhere")))));
        Api.Session elsewhere = outsider.inWorkspace(other);
        UUID contact = contact(elsewhere, "ada@example.com");
        mvc.perform(elsewhere.delete("/api/v1/contacts/{id}", contact))
                .andExpect(status().isNoContent());

        // WHEN
        // THEN
        mvc.perform(owner.get("/api/v1/audit-events"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.items[*].actor.email")
                                .value(not(hasItem("outsider@example.com"))));
    }

    @Test
    void given_keyAndMemberChanges_when_listingAuditLog_then_theyAreRecorded() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        people.join(owner, "editor@example.com", "EDITOR");
        String created =
                mvc.perform(
                                owner.post("/api/v1/api-keys")
                                        .content(
                                                Json.write(
                                                        Map.of(
                                                                "name",
                                                                "ci",
                                                                "scopes",
                                                                List.of("contacts:read")))))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        Object keyId = ((Map<?, ?>) Json.readMap(created).get("apiKey")).get("id");
        mvc.perform(owner.delete("/api/v1/api-keys/{id}", keyId)).andExpect(status().isNoContent());

        // WHEN
        // THEN
        mvc.perform(owner.get("/api/v1/audit-events"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.items[*].action")
                                .value(
                                        hasItems(
                                                "invitation.created",
                                                "member.joined",
                                                "api_key.created",
                                                "api_key.revoked")))
                .andExpect(jsonPath("$.items[0].action").value("api_key.revoked"))
                .andExpect(jsonPath("$.items[0].targetType").value("api_key"));
    }

    private UUID contact(Api.Session session, String email) throws Exception {
        return Bodies.id(
                mvc.perform(
                                session.post("/api/v1/contacts")
                                        .content(Json.write(Map.of("email", email))))
                        .andExpect(status().isCreated()));
    }
}
