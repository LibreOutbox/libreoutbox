// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates;

import static com.libreoutbox.support.Bodies.json;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import com.libreoutbox.support.IntegrationTest;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class TemplatePreviewContextIntegrationTest extends IntegrationTest {

    @Test
    void given_noSavedContext_when_get_then_emptyContext() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID template = template(owner);

        // WHEN
        ResultActions result =
                mvc.perform(owner.get("/api/v1/templates/{id}/preview-context", template));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.templateId").value(template.toString()))
                .andExpect(jsonPath("$.contactId").doesNotExist())
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.updatedAt").doesNotExist());
    }

    @Test
    void given_contactAndData_when_put_then_sharedWithOtherMembersAndVariablesDerived()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID template = template(owner);
        UUID contact = contact(owner, "ada@example.com");
        Api.Session viewer = people.join(owner, "viewer@example.com", "VIEWER");
        Map<String, Object> data = Map.of("order", Map.of("id", "A-1", "total", 12.5));

        // WHEN
        ResultActions saved =
                mvc.perform(
                        owner.put("/api/v1/templates/{id}/preview-context", template)
                                .content(json("contactId", contact, "data", data)));
        ResultActions shared =
                mvc.perform(viewer.get("/api/v1/templates/{id}/preview-context", template));
        ResultActions variables =
                mvc.perform(viewer.get("/api/v1/templates/{id}/variables", template));

        // THEN
        saved.andExpect(status().isOk())
                .andExpect(jsonPath("$.contactId").value(contact.toString()))
                .andExpect(jsonPath("$.data.order.id").value("A-1"))
                .andExpect(jsonPath("$.updatedAt").exists());
        shared.andExpect(jsonPath("$.contactId").value(contact.toString()));
        variables
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.truncated").value(false))
                .andExpect(
                        jsonPath("$.variables[?(@.path == 'contact.attributes.firstName')].type")
                                .value("string"))
                .andExpect(
                        jsonPath("$.variables[?(@.path == 'data.order.total')].type")
                                .value("number"))
                .andExpect(jsonPath("$.variables[?(@.path == 'data.order')].type").value("object"))
                .andExpect(jsonPath("$.variables[*].value").doesNotExist())
                .andExpect(jsonPath("$.variables[*].path").value(hasItem("workspace.name")));
    }

    @Test
    void given_invalidInput_when_put_then_validationFailed() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID template = template(owner);
        Map<String, Object> huge = new HashMap<>();
        huge.put("blob", "x".repeat(70_000));

        // WHEN
        ResultActions unknownContact =
                mvc.perform(
                        owner.put("/api/v1/templates/{id}/preview-context", template)
                                .content(json("contactId", UUID.randomUUID())));
        ResultActions tooLarge =
                mvc.perform(
                        owner.put("/api/v1/templates/{id}/preview-context", template)
                                .content(Json.write(Map.of("data", huge))));

        // THEN
        unknownContact
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("contactId"));
        tooLarge.andExpect(status().isBadRequest());
    }

    @Test
    void given_otherWorkspacesContactOrTemplate_when_access_then_rejected() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID template = template(owner);
        UUID otherWorkspace =
                Bodies.id(
                        mvc.perform(owner.post("/api/v1/workspaces").content(json("name", "B")))
                                .andExpect(status().isCreated()));
        Api.Session other = owner.inWorkspace(otherWorkspace);
        UUID foreignContact = contact(other, "eve@example.com");
        Api.Session viewer = people.join(owner, "viewer@example.com", "VIEWER");
        String keyWithoutTemplates = api.apiKey(owner, "contacts:read");

        // WHEN
        ResultActions foreignTemplate =
                mvc.perform(other.get("/api/v1/templates/{id}/preview-context", template));
        ResultActions foreignVariables =
                mvc.perform(other.get("/api/v1/templates/{id}/variables", template));
        ResultActions foreignContactPut =
                mvc.perform(
                        owner.put("/api/v1/templates/{id}/preview-context", template)
                                .content(json("contactId", foreignContact)));
        ResultActions foreignContactVariables =
                mvc.perform(
                        owner.get(
                                "/api/v1/templates/{id}/variables?contactId={c}",
                                template,
                                foreignContact));
        ResultActions viewerPut =
                mvc.perform(
                        viewer.put("/api/v1/templates/{id}/preview-context", template)
                                .content(json("data", Map.of())));
        ResultActions keyGet =
                mvc.perform(
                        Api.keyGet(
                                keyWithoutTemplates,
                                "/api/v1/templates/" + template + "/preview-context"));
        ResultActions anonymous = mvc.perform(get("/api/v1/templates/{id}/variables", template));

        // THEN
        foreignTemplate.andExpect(status().isNotFound());
        foreignVariables.andExpect(status().isNotFound());
        foreignContactPut.andExpect(status().isBadRequest());
        foreignContactVariables.andExpect(status().isNotFound());
        viewerPut.andExpect(status().isForbidden());
        keyGet.andExpect(status().isForbidden());
        anonymous.andExpect(status().isUnauthorized());
    }

    @Test
    void given_sampleContact_when_variables_then_standardContactFields() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID template = template(owner);

        // WHEN
        ResultActions result = mvc.perform(owner.get("/api/v1/templates/{id}/variables", template));

        // THEN
        result.andExpect(jsonPath("$.variables[*].path").value(hasItem("contact.email")))
                .andExpect(jsonPath("$.variables[*].path").value(hasItem("contact.attributes")))
                .andExpect(jsonPath("$.variables[*].path").value(not(hasItem("data.order"))));
    }

    private UUID template(Api.Session owner) throws Exception {
        return Bodies.id(
                mvc.perform(
                                owner.post("/api/v1/templates")
                                        .content(
                                                json(
                                                        "key",
                                                        "welcome",
                                                        "name",
                                                        "Welcome",
                                                        "category",
                                                        "TRANSACTIONAL",
                                                        "subject",
                                                        "Hi",
                                                        "html",
                                                        "<p>Hi</p>")))
                        .andExpect(status().isCreated()));
    }

    private UUID contact(Api.Session session, String email) throws Exception {
        return Bodies.id(
                mvc.perform(
                                session.post("/api/v1/contacts")
                                        .content(
                                                json(
                                                        "email",
                                                        email,
                                                        "attributes",
                                                        Map.of("firstName", "Ada"))))
                        .andExpect(status().isCreated()));
    }
}
