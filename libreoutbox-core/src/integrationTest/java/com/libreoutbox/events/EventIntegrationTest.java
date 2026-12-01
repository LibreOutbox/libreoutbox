// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events;

import static com.libreoutbox.support.Bodies.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.events.model.EventRecorded;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import com.libreoutbox.support.IntegrationTest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

@RecordApplicationEvents
class EventIntegrationTest extends IntegrationTest {
    @Autowired private ApplicationEvents recorded;

    @Test
    void given_unknownEmail_when_track_then_contactCreatedAndEventStored() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/events")
                                .content(
                                        json(
                                                "name",
                                                "order.completed",
                                                "eventId",
                                                "evt-1",
                                                "contact",
                                                Map.of("email", "Ada@Example.com"),
                                                "correlationKey",
                                                "order-7",
                                                "data",
                                                Map.of("total", 42))));

        // THEN
        result.andExpect(status().isAccepted())
                .andExpect(jsonPath("$.eventId").value("evt-1"))
                .andExpect(jsonPath("$.duplicate").value(false));
        String contactId = (String) Bodies.read(result).get("contactId");
        mvc.perform(owner.get("/api/v1/contacts/{id}", contactId))
                .andExpect(jsonPath("$.email").value("ada@example.com"));
        mvc.perform(owner.get("/api/v1/events?name=order.completed"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].correlationKey").value("order-7"))
                .andExpect(jsonPath("$.items[0].contactEmail").value("ada@example.com"))
                .andExpect(jsonPath("$.items[0].data.total").value(42));
        mvc.perform(owner.get("/api/v1/events?contactId={id}", contactId))
                .andExpect(jsonPath("$.items[*].name").value(hasItem("contact.created")));
        assertThat(recorded.stream(EventRecorded.class))
                .extracting(EventRecorded::name)
                .containsExactly("contact.created", "order.completed");
    }

    @Test
    void given_sameEventId_when_trackTwice_then_storedAndPublishedOnce() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String body =
                json(
                        "name",
                        "order.completed",
                        "eventId",
                        "evt-1",
                        "contact",
                        Map.of("email", "ada@example.com"));
        UUID first = Bodies.id(mvc.perform(owner.post("/api/v1/events").content(body)));

        // WHEN
        ResultActions second = mvc.perform(owner.post("/api/v1/events").content(body));

        // THEN
        second.andExpect(status().isAccepted())
                .andExpect(jsonPath("$.duplicate").value(true))
                .andExpect(jsonPath("$.id").value(first.toString()));
        mvc.perform(owner.get("/api/v1/events?name=order.completed"))
                .andExpect(jsonPath("$.items.length()").value(1));
        assertThat(recorded.stream(EventRecorded.class))
                .filteredOn(e -> e.name().equals("order.completed"))
                .hasSize(1);
    }

    @Test
    void given_concurrentRetries_when_track_then_storedOnce() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String key = api.apiKey(owner, "events:write", "events:read");
        // Use the key once so the parallel requests do not all record its first use.
        mvc.perform(Api.keyGet(key, "/api/v1/events")).andExpect(status().isOk());
        String body =
                json(
                        "name",
                        "order.completed",
                        "eventId",
                        "evt-race",
                        "contact",
                        Map.of("email", "race@example.com"));
        List<Callable<Integer>> calls = new ArrayList<>();

        for (int index = 0; index < 6; index++) {
            calls.add(() ->
                    mvc.perform(Api.keyPost(key, "/api/v1/events").content(body))
                            .andReturn()
                            .getResponse()
                            .getStatus());
        }

        // WHEN
        List<Integer> statuses = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(6)) {
            for (Future<Integer> future : executor.invokeAll(calls)) {
                statuses.add(future.get());
            }
        }

        // THEN
        assertThat(statuses).containsOnly(202);
        mvc.perform(Api.keyGet(key, "/api/v1/events?name=order.completed"))
                .andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(Api.keyGet(key, "/api/v1/events?name=contact.created"))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"email.opened", "contact.created", "system.tick", "Email.Sent"})
    void given_reservedName_when_track_then_rejected(String name) throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/events")
                                .content(
                                        json(
                                                "name",
                                                name,
                                                "contact",
                                                Map.of("email", "ada@example.com"))));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("name"))
                .andExpect(jsonPath("$.error.fields[0].code").value("RESERVED"));
    }

    @Test
    void given_invalidRequests_when_track_then_fieldErrors() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> contact = Map.of("email", "ada@example.com");

        // WHEN
        ResultActions badName =
                mvc.perform(
                        owner.post("/api/v1/events")
                                .content(json("name", "order completed", "contact", contact)));
        ResultActions missingContact =
                mvc.perform(owner.post("/api/v1/events").content(json("name", "order.completed")));
        ResultActions longCorrelation =
                mvc.perform(
                        owner.post("/api/v1/events")
                                .content(
                                        json(
                                                "name",
                                                "a",
                                                "contact",
                                                contact,
                                                "correlationKey",
                                                "x".repeat(201))));
        ResultActions hugeData =
                mvc.perform(
                        owner.post("/api/v1/events")
                                .content(
                                        json(
                                                "name",
                                                "a",
                                                "contact",
                                                contact,
                                                "data",
                                                Map.of("blob", "x".repeat(70_000)))));
        ResultActions future =
                mvc.perform(
                        owner.post("/api/v1/events")
                                .content(
                                        json(
                                                "name",
                                                "a",
                                                "contact",
                                                contact,
                                                "occurredAt",
                                                Instant.now().plusSeconds(3600).toString())));
        ResultActions badEmail =
                mvc.perform(
                        owner.post("/api/v1/events")
                                .content(json("name", "a", "contact", Map.of("email", "nope"))));
        ResultActions idAndEmail =
                mvc.perform(
                        owner.post("/api/v1/events")
                                .content(
                                        json(
                                                "name",
                                                "a",
                                                "contact",
                                                Map.of(
                                                        "id",
                                                        UUID.randomUUID().toString(),
                                                        "email",
                                                        "ada@example.com"))));

        // THEN
        badName.andExpect(jsonPath("$.error.fields[0].field").value("name"));
        missingContact.andExpect(jsonPath("$.error.fields[0].field").value("contact"));
        longCorrelation.andExpect(jsonPath("$.error.fields[0].field").value("correlationKey"));
        hugeData.andExpect(jsonPath("$.error.fields[0].field").value("data"));
        future.andExpect(jsonPath("$.error.fields[0].field").value("occurredAt"));
        badEmail.andExpect(jsonPath("$.error.fields[0].field").value("contact.email"));
        idAndEmail.andExpect(jsonPath("$.error.fields[0].field").value("contact"));
    }

    @Test
    void given_unknownIdOrExternalId_when_track_then_notFoundAndNothingCreated() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions byId =
                mvc.perform(
                        owner.post("/api/v1/events")
                                .content(
                                        json(
                                                "name",
                                                "a",
                                                "contact",
                                                Map.of("id", UUID.randomUUID().toString()))));
        ResultActions byExternalId =
                mvc.perform(
                        owner.post("/api/v1/events")
                                .content(json("name", "a", "contact", Map.of("externalId", "u1"))));

        // THEN
        byId.andExpect(status().isNotFound());
        byExternalId.andExpect(status().isNotFound());
        mvc.perform(owner.get("/api/v1/contacts")).andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void given_emailAndExternalId_when_track_then_contactCreatedOrLinked() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        mvc.perform(owner.post("/api/v1/contacts").content(json("email", "bob@example.com")));

        // WHEN
        ResultActions created =
                mvc.perform(
                        owner.post("/api/v1/events")
                                .content(
                                        json(
                                                "name",
                                                "a",
                                                "contact",
                                                Map.of(
                                                        "email",
                                                        "ada@example.com",
                                                        "externalId",
                                                        "u1"))));
        ResultActions linked =
                mvc.perform(
                        owner.post("/api/v1/events")
                                .content(
                                        json(
                                                "name",
                                                "a",
                                                "contact",
                                                Map.of(
                                                        "email",
                                                        "bob@example.com",
                                                        "externalId",
                                                        "u2"))));
        ResultActions byExternalId =
                mvc.perform(
                        owner.post("/api/v1/events")
                                .content(json("name", "b", "contact", Map.of("externalId", "u2"))));
        ResultActions conflicting =
                mvc.perform(
                        owner.post("/api/v1/events")
                                .content(
                                        json(
                                                "name",
                                                "a",
                                                "contact",
                                                Map.of(
                                                        "email",
                                                        "bob@example.com",
                                                        "externalId",
                                                        "u3"))));

        // THEN
        created.andExpect(status().isAccepted());
        linked.andExpect(status().isAccepted());
        byExternalId.andExpect(
                jsonPath("$.contactId").value((String) Bodies.read(linked).get("contactId")));
        conflicting.andExpect(status().isConflict());
        mvc.perform(owner.get("/api/v1/contacts?q=u1"))
                .andExpect(jsonPath("$.items[0].email").value("ada@example.com"));
    }

    @Test
    void given_contactOfOtherWorkspace_when_trackById_then_notFound() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID ada =
                Bodies.id(
                        mvc.perform(
                                owner.post("/api/v1/contacts")
                                        .content(json("email", "a@example.com"))));
        Api.Session other =
                owner.inWorkspace(
                        Bodies.id(
                                mvc.perform(
                                        owner.post("/api/v1/workspaces")
                                                .content(json("name", "Other")))));

        // WHEN
        ResultActions result =
                mvc.perform(
                        other.post("/api/v1/events")
                                .content(
                                        json(
                                                "name",
                                                "a",
                                                "contact",
                                                Map.of("id", ada.toString()))));

        // THEN
        result.andExpect(status().isNotFound());
        mvc.perform(other.get("/api/v1/events")).andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void given_viewerAndScopedKeys_when_trackingAndListing_then_permissionsEnforced()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Api.Session viewer = people.join(owner, "viewer@example.com", "VIEWER");
        String writer = api.apiKey(owner, "events:write");
        String reader = api.apiKey(owner, "events:read");
        String body = json("name", "a", "contact", Map.of("email", "ada@example.com"));

        // WHEN
        ResultActions viewerPost = mvc.perform(viewer.post("/api/v1/events").content(body));
        ResultActions viewerList = mvc.perform(viewer.get("/api/v1/events"));
        ResultActions writerPost = mvc.perform(Api.keyPost(writer, "/api/v1/events").content(body));
        ResultActions writerList = mvc.perform(Api.keyGet(writer, "/api/v1/events"));
        ResultActions readerPost = mvc.perform(Api.keyPost(reader, "/api/v1/events").content(body));

        // THEN
        viewerPost.andExpect(status().isForbidden());
        viewerList.andExpect(status().isOk());
        writerPost.andExpect(status().isAccepted());
        writerList.andExpect(status().isForbidden());
        readerPost.andExpect(status().isForbidden());
    }
}
