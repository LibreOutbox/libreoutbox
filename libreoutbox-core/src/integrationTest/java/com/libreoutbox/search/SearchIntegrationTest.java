// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.search;

import static com.libreoutbox.support.Bodies.json;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import com.libreoutbox.support.IntegrationTest;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class SearchIntegrationTest extends IntegrationTest {

    @Test
    void given_records_when_searchByToken_then_typedHitsOfEachMatchingType() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID contact = contact(owner, "news-reader@example.com", "news-crm");
        audience(owner, "news-fans");
        trackEvent(owner, "news-evt-1");

        // WHEN
        ResultActions result = mvc.perform(owner.get("/api/v1/search?q=news"));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("TOKEN"))
                .andExpect(jsonPath("$.hits[?(@.type == 'CONTACT')].id").value(contact.toString()))
                .andExpect(
                        jsonPath("$.hits[?(@.type == 'CONTACT')].label")
                                .value("news-reader@example.com"))
                .andExpect(
                        jsonPath("$.hits[?(@.type == 'AUDIENCE')].secondaryLabel")
                                .value("news-fans"))
                .andExpect(jsonPath("$.hits[*].type").value(not(hasItem("EVENT"))));
    }

    @Test
    void given_eventId_when_searchByExactToken_then_eventHit() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        contact(owner, "ada@example.com", null);
        trackEvent(owner, "order-4711");

        // WHEN
        ResultActions exact = mvc.perform(owner.get("/api/v1/search?q=order-4711"));
        ResultActions prefixOnly = mvc.perform(owner.get("/api/v1/search?q=order-47"));

        // THEN
        exact.andExpect(
                jsonPath("$.hits[?(@.type == 'EVENT')].secondaryLabel").value("order-4711"));
        prefixOnly.andExpect(jsonPath("$.hits[*].type").value(not(hasItem("EVENT"))));
    }

    @Test
    void given_uuidAndEmail_when_search_then_classifiedAndExactlyMatched() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID contact = contact(owner, "grace@example.com", null);

        // WHEN
        ResultActions byId = mvc.perform(owner.get("/api/v1/search?q={id}", contact));
        ResultActions byEmail = mvc.perform(owner.get("/api/v1/search?q=GRACE@exa"));
        ResultActions text = mvc.perform(owner.get("/api/v1/search?q=grace hopper"));

        // THEN
        byId.andExpect(jsonPath("$.kind").value("UUID"))
                .andExpect(jsonPath("$.hits[*].id").value(contains(contact.toString())));
        byEmail.andExpect(jsonPath("$.kind").value("EMAIL"))
                .andExpect(jsonPath("$.hits[*].id").value(contains(contact.toString())));
        text.andExpect(jsonPath("$.kind").value("TEXT")).andExpect(jsonPath("$.hits").isEmpty());
    }

    @Test
    void given_limitedKey_when_search_then_onlyPermittedTypesAreSearched() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        contact(owner, "lin@example.com", null);
        audience(owner, "lin-audience");
        String audiencesOnly = api.apiKey(owner, "audiences:read");
        String noReadScope = api.apiKey(owner, "messages:send");

        // WHEN
        ResultActions limited = mvc.perform(Api.keyGet(audiencesOnly, "/api/v1/search?q=lin"));
        ResultActions forbidden = mvc.perform(Api.keyGet(noReadScope, "/api/v1/search?q=lin"));

        // THEN
        limited.andExpect(status().isOk())
                .andExpect(jsonPath("$.hits[*].type").value(contains("AUDIENCE")));
        forbidden.andExpect(status().isForbidden());
    }

    @Test
    void given_otherWorkspaceAndAnonymous_when_search_then_nothingLeaks() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        contact(owner, "secret@example.com", null);
        UUID other =
                Bodies.id(
                        mvc.perform(owner.post("/api/v1/workspaces").content(json("name", "B")))
                                .andExpect(status().isCreated()));

        // WHEN
        ResultActions otherWorkspace =
                mvc.perform(owner.inWorkspace(other).get("/api/v1/search?q=secret"));
        ResultActions anonymous = mvc.perform(get("/api/v1/search?q=secret"));
        ResultActions blank = mvc.perform(owner.get("/api/v1/search").param("q", " "));

        // THEN
        otherWorkspace.andExpect(status().isOk()).andExpect(jsonPath("$.hits").isEmpty());
        anonymous.andExpect(status().isUnauthorized());
        blank.andExpect(status().isBadRequest());
    }

    private UUID contact(Api.Session owner, String email, String externalId) throws Exception {
        Map<String, Object> body =
                externalId == null
                        ? Map.of("email", email)
                        : Map.of("email", email, "externalId", externalId);

        return Bodies.id(
                mvc.perform(owner.post("/api/v1/contacts").content(Json.write(body)))
                        .andExpect(status().isCreated()));
    }

    private void audience(Api.Session owner, String key) throws Exception {
        mvc.perform(
                        owner.post("/api/v1/audiences")
                                .content(
                                        json(
                                                "key",
                                                key,
                                                "name",
                                                "Audience " + key,
                                                "definition",
                                                Map.of())))
                .andExpect(status().isCreated());
    }

    private void trackEvent(Api.Session owner, String eventId) throws Exception {
        mvc.perform(
                        owner.post("/api/v1/events")
                                .content(
                                        json(
                                                "name",
                                                "order.completed",
                                                "eventId",
                                                eventId,
                                                "contact",
                                                Map.of("email", "ada@example.com"))))
                .andExpect(status().isAccepted());
    }
}
