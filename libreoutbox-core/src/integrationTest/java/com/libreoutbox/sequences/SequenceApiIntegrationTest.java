// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class SequenceApiIntegrationTest extends SequenceTestBase {
    private static Map<String, Object> welcome() {
        return definition(
                eventTrigger("user.signed_up"),
                "ONCE",
                steps(
                        "welcome",
                        Map.of("type", "SEND_EMAIL", "template", "welcome", "next", "end"),
                        "end",
                        Map.of("type", "EXIT", "reason", "done")));
    }

    @Test
    void given_validDraft_when_lifecycle_then_versionedPublishedPausedResumedAndArchived()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        publishedTemplate(owner, "welcome");
        UUID id =
                Bodies.id(
                        createSequence(owner, "onboarding", welcome())
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.status").value("DRAFT"))
                                .andExpect(jsonPath("$.definition.reentry").value("ONCE"))
                                .andExpect(jsonPath("$.hasUnpublishedChanges").value(true)));

        // WHEN
        ResultActions published = mvc.perform(owner.post("/api/v1/sequences/{id}/publish", id));

        // THEN
        published
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.publishedVersion").value(1))
                .andExpect(jsonPath("$.hasUnpublishedChanges").value(false));
        mvc.perform(owner.post("/api/v1/sequences/{id}/publish", id))
                .andExpect(jsonPath("$.publishedVersion").value(1));
        mvc.perform(
                        owner.patch("/api/v1/sequences/{id}", id)
                                .content(Bodies.json("name", "Renamed", "description", "Hello")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renamed"))
                .andExpect(jsonPath("$.description").value("Hello"));
        Map<String, Object> changed = welcome();
        changed.put("reentry", "CONCURRENT");
        mvc.perform(
                        owner.patch("/api/v1/sequences/{id}", id)
                                .content(Bodies.json("definition", changed)))
                .andExpect(jsonPath("$.hasUnpublishedChanges").value(true));
        mvc.perform(owner.post("/api/v1/sequences/{id}/publish", id))
                .andExpect(jsonPath("$.publishedVersion").value(2));
        mvc.perform(owner.get("/api/v1/sequences/{id}/versions", id))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].version").value(2))
                .andExpect(jsonPath("$.items[0].definition.reentry").value("CONCURRENT"));
        mvc.perform(owner.post("/api/v1/sequences/{id}/resume", id))
                .andExpect(status().isConflict());
        mvc.perform(owner.post("/api/v1/sequences/{id}/pause", id))
                .andExpect(jsonPath("$.status").value("PAUSED"));
        mvc.perform(owner.post("/api/v1/sequences/{id}/pause", id))
                .andExpect(status().isConflict());
        mvc.perform(owner.post("/api/v1/sequences/{id}/resume", id))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        mvc.perform(owner.get("/api/v1/sequences?status=ACTIVE"))
                .andExpect(jsonPath("$.items", hasSize(1)));
        mvc.perform(owner.get("/api/v1/stats/overview"))
                .andExpect(jsonPath("$.activeSequences").value(1));
        mvc.perform(owner.delete("/api/v1/sequences/{id}", id)).andExpect(status().isNoContent());
        mvc.perform(owner.delete("/api/v1/sequences/{id}", id)).andExpect(status().isNoContent());
        mvc.perform(owner.get("/api/v1/sequences/{id}", id))
                .andExpect(jsonPath("$.status").value("ARCHIVED"));
        mvc.perform(owner.patch("/api/v1/sequences/{id}", id).content(Bodies.json("name", "X")))
                .andExpect(status().isConflict());
        mvc.perform(owner.post("/api/v1/sequences/{id}/publish", id))
                .andExpect(status().isConflict());
        mvc.perform(owner.get("/api/v1/audit-events"))
                .andExpect(jsonPath("$.items[*].action", hasItem("sequence.published")))
                .andExpect(jsonPath("$.items[*].action", hasItem("sequence.deleted")));
    }

    @Test
    void given_invalidDefinition_when_create_then_fieldErrorsWithDefinitionPaths()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> invalid =
                definition(
                        eventTrigger("user.signed_up"),
                        "ONCE",
                        steps(
                                "first",
                                Map.of("type", "DELAY", "duration", "P400D", "next", "missing"),
                                "orphan",
                                Map.of("type", "EXIT", "template", "x")));

        // WHEN
        ResultActions result = createSequence(owner, "broken", invalid);

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(
                        jsonPath(
                                "$.error.fields[*].field",
                                hasItem("definition.steps.first.duration")))
                .andExpect(
                        jsonPath("$.error.fields[*].field", hasItem("definition.steps.first.next")))
                .andExpect(jsonPath("$.error.fields[*].field", hasItem("definition.steps.orphan")))
                .andExpect(
                        jsonPath(
                                "$.error.fields[*].field",
                                hasItem("definition.steps.orphan.template")));
        createSequence(owner, "Bad Key", welcome())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("key"));
    }

    @Test
    void given_definitions_when_validate_then_errorsAndMissingReferenceWarnings() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> webhook =
                definition(
                        Map.of(
                                "type",
                                "SCHEDULE",
                                "cron",
                                "0 */5 * * * *",
                                "timezone",
                                "Europe/Sofia"),
                        "ONCE",
                        steps("call", Map.of("type", "WEBHOOK", "webhook", "crm")));

        // WHEN
        ResultActions valid =
                mvc.perform(
                        owner.post("/api/v1/sequences/validate")
                                .content(Bodies.json("definition", welcome())));
        ResultActions invalid =
                mvc.perform(
                        owner.post("/api/v1/sequences/validate")
                                .content(Bodies.json("definition", webhook)));

        // THEN
        valid.andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.errors", hasSize(0)))
                .andExpect(jsonPath("$.warnings[0].path").value("steps.welcome.template"));
        invalid.andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.errors[0].path").value("trigger.cron"))
                .andExpect(jsonPath("$.warnings[0].path").value("steps.call.webhook"));
    }

    @Test
    void given_draftWithMissingTemplate_when_publish_then_rejected() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID id =
                Bodies.id(
                        createSequence(owner, "onboarding", welcome())
                                .andExpect(status().isCreated()));

        // WHEN
        ResultActions result = mvc.perform(owner.post("/api/v1/sequences/{id}/publish", id));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(
                        jsonPath("$.error.fields[0].field")
                                .value("definition.steps.welcome.template"));
        mvc.perform(owner.get("/api/v1/sequences/{id}", id))
                .andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    void given_existingKey_when_createOrRename_then_conflict() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        createSequence(owner, "one", welcome()).andExpect(status().isCreated());
        UUID two =
                Bodies.id(createSequence(owner, "two", welcome()).andExpect(status().isCreated()));

        // WHEN
        ResultActions duplicate = createSequence(owner, "one", welcome());

        // THEN
        duplicate
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.fields[0].code").value("DUPLICATE"));
        mvc.perform(owner.patch("/api/v1/sequences/{id}", two).content(Bodies.json("key", "one")))
                .andExpect(status().isConflict());
    }

    @Test
    void given_otherWorkspaceOrMissingPermission_when_accessing_then_notFoundOrForbidden()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        publishedTemplate(owner, "welcome");
        UUID id = activeSequence(owner, "onboarding", welcome());
        Api.Session viewer = people.join(owner, "viewer@example.com", "VIEWER");
        UUID otherWorkspace =
                Bodies.id(
                        mvc.perform(
                                        owner.post("/api/v1/workspaces")
                                                .content(Bodies.json("name", "Other")))
                                .andExpect(status().isCreated()));
        Api.Session other = owner.inWorkspace(otherWorkspace);
        String readKey = api.apiKey(owner, "sequences:read");

        // WHEN
        ResultActions crossWorkspace = mvc.perform(other.get("/api/v1/sequences/{id}", id));

        // THEN
        crossWorkspace.andExpect(status().isNotFound());
        mvc.perform(other.post("/api/v1/sequences/{id}/publish", id))
                .andExpect(status().isNotFound());
        mvc.perform(other.delete("/api/v1/sequences/{id}", id)).andExpect(status().isNotFound());
        mvc.perform(other.get("/api/v1/sequences/{id}/runs", id)).andExpect(status().isNotFound());
        mvc.perform(other.get("/api/v1/sequences/{id}/stats", id)).andExpect(status().isNotFound());
        mvc.perform(other.get("/api/v1/sequences")).andExpect(jsonPath("$.items", hasSize(0)));
        mvc.perform(viewer.get("/api/v1/sequences/{id}", id)).andExpect(status().isOk());
        mvc.perform(viewer.post("/api/v1/sequences/{id}/pause", id))
                .andExpect(status().isForbidden());
        createSequence(viewer, "viewer", welcome()).andExpect(status().isForbidden());
        mvc.perform(Api.keyGet(readKey, "/api/v1/sequences/{id}", id)).andExpect(status().isOk());
        mvc.perform(Api.keyPost(readKey, "/api/v1/sequences/{id}/publish", id))
                .andExpect(status().isForbidden());
    }
}
