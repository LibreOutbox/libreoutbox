// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts;

import static com.libreoutbox.support.Bodies.json;
import static com.libreoutbox.support.Bodies.map;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import com.libreoutbox.support.IntegrationTest;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class ContactIntegrationTest extends IntegrationTest {

    @Test
    void given_validContact_when_create_then_storedNormalizedAndReturned() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions created =
                mvc.perform(
                        owner.post("/api/v1/contacts")
                                .content(
                                        json(
                                                "email",
                                                "  Ada@Example.COM ",
                                                "externalId",
                                                "user-42",
                                                "subscribed",
                                                true,
                                                "attributes",
                                                Map.of("firstName", "Ада", "plan", "pro"))));

        // THEN
        created.andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("ada@example.com"))
                .andExpect(jsonPath("$.externalId").value("user-42"))
                .andExpect(jsonPath("$.subscribed").value(true))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.attributes.firstName").value("Ада"));
        mvc.perform(owner.get("/api/v1/contacts/{id}", Bodies.id(created)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attributes.plan").value("pro"));
    }

    @Test
    void given_existingEmailInOtherCase_when_create_then_conflict() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        create(owner, "ada@example.com");

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/contacts").content(json("email", "ADA@example.com")));

        // THEN
        result.andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONFLICT"));
    }

    @Test
    void given_existingExternalId_when_create_then_conflict() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        mvc.perform(
                owner.post("/api/v1/contacts")
                        .content(json("email", "ada@example.com", "externalId", "u1")));

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/contacts")
                                .content(json("email", "bob@example.com", "externalId", "u1")));

        // THEN
        result.andExpect(status().isConflict());
    }

    @ParameterizedTest
    @CsvSource({
        "email, not-an-email, email, INVALID",
        "email, a b@example.com, email, INVALID",
        "email, '', email, REQUIRED",
        "externalId, has space, externalId, INVALID",
        "externalId, 'x/y', externalId, INVALID"
    })
    void given_invalidField_when_create_then_fieldError(
            String field, String value, String errorField, String code) throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> body = map("email", "ada@example.com");
        body.put(field, value);

        // WHEN
        ResultActions result =
                mvc.perform(owner.post("/api/v1/contacts").content(Json.write(body)));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fields[*].field").value(hasItem(errorField)))
                .andExpect(jsonPath("$.error.fields[*].code").value(hasItem(code)));
    }

    @Test
    void given_invalidAttributeKey_when_create_then_fieldError() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/contacts")
                                .content(
                                        json(
                                                "email",
                                                "ada@example.com",
                                                "attributes",
                                                Map.of("first name", "Ada"))));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("attributes"));
    }

    @Test
    void given_tooLargeAttributes_when_create_then_fieldError() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/contacts")
                                .content(
                                        json(
                                                "email",
                                                "ada@example.com",
                                                "attributes",
                                                Map.of("bio", "x".repeat(70_000)))));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("attributes"));
    }

    @Test
    void given_contacts_when_listWithSearchAndFilter_then_matchingPage() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        mvc.perform(
                owner.post("/api/v1/contacts")
                        .content(
                                json(
                                        "email",
                                        "ada@example.com",
                                        "externalId",
                                        "CRM-1",
                                        "subscribed",
                                        true)));
        mvc.perform(owner.post("/api/v1/contacts").content(json("email", "bob@example.com")));
        create(owner, "carol@sample.org");

        // WHEN
        ResultActions byExternalId = mvc.perform(owner.get("/api/v1/contacts?q=CRM-1"));
        ResultActions byPrefix = mvc.perform(owner.get("/api/v1/contacts?q=ADA@&size=1"));
        ResultActions infix = mvc.perform(owner.get("/api/v1/contacts?q=example.com"));
        ResultActions unsubscribed = mvc.perform(owner.get("/api/v1/contacts?subscribed=false"));
        ResultActions wildcard = mvc.perform(owner.get("/api/v1/contacts?q=%25"));

        // THEN
        byExternalId
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].email").value("ada@example.com"));
        byPrefix.andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].email").value("ada@example.com"))
                .andExpect(jsonPath("$.page.number").value(0))
                .andExpect(jsonPath("$.page.size").value(1))
                .andExpect(jsonPath("$.page.hasNext").value(false))
                .andExpect(jsonPath("$.page.totalElements").doesNotExist());
        infix.andExpect(jsonPath("$.items.length()").value(0));
        unsubscribed
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].email").value("bob@example.com"))
                .andExpect(jsonPath("$.items[0].status").value("ACTIVE"));
        wildcard.andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void given_noConsentGiven_when_create_then_notSubscribedButActive() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions withoutConsent =
                mvc.perform(
                        owner.post("/api/v1/contacts").content(json("email", "ada@example.com")));
        ResultActions withConsent =
                mvc.perform(
                        owner.post("/api/v1/contacts")
                                .content(json("email", "bob@example.com", "subscribed", true)));

        // THEN
        withoutConsent
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.subscribed").value(false))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        withConsent
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.subscribed").value(true))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void given_tooLongSearch_when_list_then_validationFailed() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions result =
                mvc.perform(owner.get("/api/v1/contacts").param("q", "x".repeat(321)));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    @Test
    void given_attributes_when_patch_then_mergedPerKeyAndNullRemoves() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID id =
                Bodies.id(
                        mvc.perform(
                                owner.post("/api/v1/contacts")
                                        .content(
                                                json(
                                                        "email",
                                                        "ada@example.com",
                                                        "externalId",
                                                        "u1",
                                                        "attributes",
                                                        Map.of("a", 1, "b", 2)))));

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.patch("/api/v1/contacts/{id}", id)
                                .content(
                                        json(
                                                "externalId",
                                                "",
                                                "attributes",
                                                map("a", null, "c", Map.of("d", true)))));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.attributes.a").doesNotExist())
                .andExpect(jsonPath("$.attributes.b").value(2))
                .andExpect(jsonPath("$.attributes.c.d").value(true))
                .andExpect(jsonPath("$.externalId").doesNotExist());
    }

    @Test
    void given_otherContactsEmail_when_patchEmail_then_conflict() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        create(owner, "ada@example.com");
        UUID bob = create(owner, "bob@example.com");

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.patch("/api/v1/contacts/{id}", bob)
                                .content(json("email", "Ada@example.com")));

        // THEN
        result.andExpect(status().isConflict());
    }

    @Test
    void given_newEmail_when_patchEmail_then_changedAndNormalized() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID ada = create(owner, "ada@example.com");

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.patch("/api/v1/contacts/{id}", ada)
                                .content(json("email", "Ada.Lovelace@example.com")));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("ada.lovelace@example.com"));
    }

    @Test
    void given_subscribedContact_when_patchSubscription_then_statusFollows() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID ada = create(owner, "ada@example.com");

        // WHEN
        ResultActions unsubscribed =
                mvc.perform(
                        owner.patch("/api/v1/contacts/{id}", ada)
                                .content(json("subscribed", false)));
        ResultActions resubscribed =
                mvc.perform(
                        owner.patch("/api/v1/contacts/{id}", ada)
                                .content(json("subscribed", true)));

        // THEN
        unsubscribed
                .andExpect(jsonPath("$.subscribed").value(false))
                .andExpect(jsonPath("$.status").value("UNSUBSCRIBED"));
        resubscribed
                .andExpect(jsonPath("$.subscribed").value(true))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void given_contactWithEvents_when_delete_then_contactAndEventsErased() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID ada = create(owner, "ada@example.com");
        mvc.perform(
                        owner.post("/api/v1/events")
                                .content(
                                        json(
                                                "name",
                                                "order.completed",
                                                "contact",
                                                Map.of("id", ada.toString()))))
                .andExpect(status().isAccepted());

        // WHEN
        ResultActions result = mvc.perform(owner.delete("/api/v1/contacts/{id}", ada));

        // THEN
        result.andExpect(status().isNoContent());
        mvc.perform(owner.get("/api/v1/contacts/{id}", ada)).andExpect(status().isNotFound());
        mvc.perform(owner.get("/api/v1/events?contactId={id}", ada))
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(owner.get("/api/v1/audit-events"))
                .andExpect(jsonPath("$.items[*].action").value(hasItem("contact.deleted")));
    }

    @Test
    void given_contactOfOtherWorkspace_when_accessing_then_notFound() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID ada = create(owner, "ada@example.com");
        Api.Session other = owner.inWorkspace(createWorkspace(owner));

        // WHEN
        ResultActions get = mvc.perform(other.get("/api/v1/contacts/{id}", ada));
        ResultActions patch =
                mvc.perform(
                        other.patch("/api/v1/contacts/{id}", ada)
                                .content(json("subscribed", false)));
        ResultActions delete = mvc.perform(other.delete("/api/v1/contacts/{id}", ada));
        ResultActions list = mvc.perform(other.get("/api/v1/contacts"));

        // THEN
        get.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
        patch.andExpect(status().isNotFound());
        delete.andExpect(status().isNotFound());
        list.andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(owner.get("/api/v1/contacts/{id}", ada))
                .andExpect(jsonPath("$.subscribed").value(true));
    }

    @Test
    void given_sameEmailInOtherWorkspace_when_create_then_allowed() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        create(owner, "ada@example.com");
        Api.Session other = owner.inWorkspace(createWorkspace(owner));

        // WHEN
        ResultActions result =
                mvc.perform(
                        other.post("/api/v1/contacts").content(json("email", "ada@example.com")));

        // THEN
        result.andExpect(status().isCreated());
    }

    @Test
    void given_viewer_when_writingContacts_then_forbiddenButReadingAllowed() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID ada = create(owner, "ada@example.com");
        Api.Session viewer = people.join(owner, "viewer@example.com", "VIEWER");

        // WHEN
        ResultActions list = mvc.perform(viewer.get("/api/v1/contacts"));
        ResultActions post =
                mvc.perform(
                        viewer.post("/api/v1/contacts").content(json("email", "x@example.com")));
        ResultActions patch =
                mvc.perform(
                        viewer.patch("/api/v1/contacts/{id}", ada)
                                .content(json("subscribed", false)));
        ResultActions delete = mvc.perform(viewer.delete("/api/v1/contacts/{id}", ada));

        // THEN
        list.andExpect(status().isOk());
        post.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        patch.andExpect(status().isForbidden());
        delete.andExpect(status().isForbidden());
    }

    @Test
    void given_apiKeyScopes_when_callingContacts_then_scopesEnforced() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String reader = api.apiKey(owner, "contacts:read");
        String writer = api.apiKey(owner, "contacts:write");
        String unrelated = api.apiKey(owner, "events:write");

        // WHEN
        ResultActions denied =
                mvc.perform(
                        Api.keyPost(reader, "/api/v1/contacts")
                                .content(json("email", "a@example.com")));
        ResultActions created =
                mvc.perform(
                        Api.keyPost(writer, "/api/v1/contacts")
                                .content(json("email", "a@example.com")));
        ResultActions listed = mvc.perform(Api.keyGet(reader, "/api/v1/contacts"));
        ResultActions hidden = mvc.perform(Api.keyGet(unrelated, "/api/v1/contacts"));

        // THEN
        denied.andExpect(status().isForbidden());
        created.andExpect(status().isCreated());
        listed.andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));
        hidden.andExpect(status().isForbidden());
    }

    @Test
    void given_unauthenticated_when_listContacts_then_unauthorized() throws Exception {
        // WHEN
        ResultActions result = mvc.perform(MockMvcRequestBuilders.get("/api/v1/contacts"));

        // THEN
        result.andExpect(status().isUnauthorized());
    }

    @Test
    void given_unknownContact_when_get_then_notFound() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions result = mvc.perform(owner.get("/api/v1/contacts/{id}", UUID.randomUUID()));

        // THEN
        result.andExpect(status().isNotFound());
    }

    /** Creates a contact that agreed to marketing email. */
    private UUID create(Api.Session session, String email) throws Exception {
        return Bodies.id(
                mvc.perform(
                                session.post("/api/v1/contacts")
                                        .content(json("email", email, "subscribed", true)))
                        .andExpect(status().isCreated()));
    }

    private UUID createWorkspace(Api.Session owner) throws Exception {
        return Bodies.id(
                mvc.perform(owner.post("/api/v1/workspaces").content(json("name", "Other")))
                        .andExpect(status().isCreated()));
    }
}
