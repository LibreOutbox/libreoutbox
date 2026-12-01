// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences;

import static com.libreoutbox.support.Bodies.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.audiences.model.AudienceBatch;
import com.libreoutbox.audiences.model.AudienceSnapshot;
import com.libreoutbox.audiences.service.AudienceEvaluationService;
import com.libreoutbox.audiences.service.AudienceService;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import com.libreoutbox.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class AudienceIntegrationTest extends IntegrationTest {
    private static final Map<String, Object> PRO =
            Map.of("path", "contact.attributes.plan", "op", "eq", "value", "pro");

    @Autowired private AudienceEvaluationService evaluation;
    @Autowired private AudienceService audiences;

    @Test
    void given_validAudience_when_createAndGet_then_returned() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions created =
                mvc.perform(
                        owner.post("/api/v1/audiences")
                                .content(
                                        json(
                                                "key",
                                                "pro",
                                                "name",
                                                " Pro customers ",
                                                "description",
                                                "Paying",
                                                "definition",
                                                PRO)));

        // THEN
        created.andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value("pro"))
                .andExpect(jsonPath("$.name").value("Pro customers"))
                .andExpect(jsonPath("$.definition.op").value("eq"));
        mvc.perform(owner.get("/api/v1/audiences/{id}", Bodies.id(created)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Paying"));
        mvc.perform(owner.get("/api/v1/audiences"))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void given_duplicateKey_when_create_then_conflict() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        createAudience(owner, "pro", PRO);

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/audiences")
                                .content(
                                        json(
                                                "key",
                                                "pro",
                                                "name",
                                                "Again",
                                                "definition",
                                                Map.of())));

        // THEN
        result.andExpect(status().isConflict());
    }

    @Test
    void given_invalidDefinitionOrKey_when_create_then_fieldErrors() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions badPath =
                mvc.perform(
                        owner.post("/api/v1/audiences")
                                .content(
                                        json(
                                                "key",
                                                "x",
                                                "name",
                                                "X",
                                                "definition",
                                                Map.of(
                                                        "path",
                                                        "event.name",
                                                        "op",
                                                        "eq",
                                                        "value",
                                                        "a"))));
        ResultActions badOp =
                mvc.perform(
                        owner.post("/api/v1/audiences")
                                .content(
                                        json(
                                                "key",
                                                "x",
                                                "name",
                                                "X",
                                                "definition",
                                                Map.of("path", "contact.email", "op", "regex"))));
        ResultActions badKey =
                mvc.perform(
                        owner.post("/api/v1/audiences")
                                .content(
                                        json(
                                                "key",
                                                "Not Valid",
                                                "name",
                                                "X",
                                                "definition",
                                                Map.of())));
        ResultActions missingDefinition =
                mvc.perform(owner.post("/api/v1/audiences").content(json("key", "x", "name", "X")));

        // THEN
        badPath.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("definition"));
        badOp.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("definition"));
        badKey.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("key"));
        missingDefinition
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].code").value("REQUIRED"));
    }

    @Test
    void given_mixedContacts_when_estimate_then_countsMatchedEligibleAndExclusions()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        seedContacts(owner);

        // WHEN
        ResultActions pro =
                mvc.perform(
                        owner.post("/api/v1/audiences/estimate").content(json("definition", PRO)));
        ResultActions everyone =
                mvc.perform(
                        owner.post("/api/v1/audiences/estimate")
                                .content(json("definition", Map.of())));

        // THEN
        pro.andExpect(status().isOk())
                .andExpect(jsonPath("$.matched").value(3))
                .andExpect(jsonPath("$.eligible").value(1))
                .andExpect(jsonPath("$.excludedUnsubscribed").value(1))
                .andExpect(jsonPath("$.excludedSuppressed").value(1));
        everyone.andExpect(jsonPath("$.matched").value(4))
                .andExpect(jsonPath("$.eligible").value(2));
    }

    @Test
    void given_audience_when_listContacts_then_onlyEligibleContactsPaged() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        seedContacts(owner);
        UUID everyone = createAudience(owner, "everyone", Map.of());

        // WHEN
        Map<String, Object> firstPage =
                Bodies.read(
                        mvc.perform(owner.get("/api/v1/audiences/{id}/contacts?size=1", everyone))
                                .andExpect(status().isOk()));
        @SuppressWarnings("unchecked")
        String cursor = (String) ((Map<String, Object>) firstPage.get("page")).get("nextCursor");
        ResultActions secondPage =
                mvc.perform(
                        owner.get(
                                "/api/v1/audiences/{id}/contacts?size=1&cursor={cursor}",
                                everyone,
                                cursor));
        ResultActions all = mvc.perform(owner.get("/api/v1/audiences/{id}/contacts", everyone));

        // THEN
        assertThat((List<?>) firstPage.get("items")).hasSize(1);
        secondPage
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.page.hasNext").value(false))
                .andExpect(jsonPath("$.page.nextCursor").doesNotExist());
        all.andExpect(
                jsonPath("$.items[*].email")
                        .value(containsInAnyOrder("pro@example.com", "free@example.com")));
    }

    @Test
    void given_seededContacts_when_scanningIncrementally_then_everyEligibleContactOnce()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        seedContacts(owner);

        // WHEN
        AudienceBatch first = evaluation.eligibleAfter(owner.workspaceId(), Map.of(), null, 1);
        AudienceBatch second =
                evaluation.eligibleAfter(owner.workspaceId(), Map.of(), first.cursor(), 1);
        AudienceBatch third =
                evaluation.eligibleAfter(owner.workspaceId(), Map.of(), second.cursor(), 1);
        AudienceBatch pro = evaluation.eligibleAfter(owner.workspaceId(), PRO, null, 10);

        // THEN
        assertThat(first.contacts()).hasSize(1);
        assertThat(second.contacts()).hasSize(1).doesNotContainAnyElementsOf(first.contacts());
        assertThat(third.contacts()).isEmpty();
        assertThat(third.done()).isTrue();
        assertThat(pro.contacts())
                .extracting(ContactSnapshot::email)
                .containsExactly("pro@example.com");
        assertThat(pro.done()).isTrue();
    }

    @Test
    void given_audience_when_patchAndArchive_then_updatedAndHiddenFromDefaultList()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID id = createAudience(owner, "pro", PRO);
        createAudience(owner, "taken", Map.of());

        // WHEN
        ResultActions renamed =
                mvc.perform(
                        owner.patch("/api/v1/audiences/{id}", id)
                                .content(
                                        json(
                                                "name",
                                                "Renamed",
                                                "description",
                                                "",
                                                "definition",
                                                Map.of(),
                                                "archived",
                                                true)));
        ResultActions keyConflict =
                mvc.perform(
                        owner.patch("/api/v1/audiences/{id}", id).content(json("key", "taken")));
        ResultActions invalidDefinition =
                mvc.perform(
                        owner.patch("/api/v1/audiences/{id}", id)
                                .content(json("definition", Map.of("all", List.of()))));

        // THEN
        renamed.andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renamed"))
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.archivedAt").exists());
        keyConflict.andExpect(status().isConflict());
        invalidDefinition.andExpect(status().isBadRequest());
        mvc.perform(owner.get("/api/v1/audiences"))
                .andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(owner.get("/api/v1/audiences?includeArchived=true"))
                .andExpect(jsonPath("$.items.length()").value(2));
        mvc.perform(owner.patch("/api/v1/audiences/{id}", id).content(json("archived", false)))
                .andExpect(jsonPath("$.archivedAt").doesNotExist());
    }

    @Test
    void given_audience_when_findForCampaigns_then_snapshotOnlyInOwnWorkspace() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID id = createAudience(owner, "pro", PRO);

        // WHEN
        AudienceSnapshot byId = audiences.find(owner.workspaceId(), id).orElseThrow();
        AudienceSnapshot byKey = audiences.findByKey(owner.workspaceId(), "pro").orElseThrow();

        // THEN
        assertThat(byId).isEqualTo(byKey);
        assertThat(byId.definition()).isEqualTo(PRO);
        assertThat(audiences.find(UUID.randomUUID(), id)).isEmpty();
    }

    @Test
    void given_audience_when_delete_then_gone() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID id = createAudience(owner, "pro", PRO);

        // WHEN
        ResultActions result = mvc.perform(owner.delete("/api/v1/audiences/{id}", id));

        // THEN
        result.andExpect(status().isNoContent());
        mvc.perform(owner.get("/api/v1/audiences/{id}", id)).andExpect(status().isNotFound());
    }

    @Test
    void given_audienceOfOtherWorkspace_when_accessing_then_notFound() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID id = createAudience(owner, "pro", PRO);
        Api.Session other =
                owner.inWorkspace(
                        Bodies.id(
                                mvc.perform(
                                        owner.post("/api/v1/workspaces")
                                                .content(json("name", "Other")))));

        // WHEN
        ResultActions get = mvc.perform(other.get("/api/v1/audiences/{id}", id));
        ResultActions patch =
                mvc.perform(
                        other.patch("/api/v1/audiences/{id}", id)
                                .content(json("name", "Hijacked")));
        ResultActions contacts = mvc.perform(other.get("/api/v1/audiences/{id}/contacts", id));
        ResultActions delete = mvc.perform(other.delete("/api/v1/audiences/{id}", id));

        // THEN
        get.andExpect(status().isNotFound());
        patch.andExpect(status().isNotFound());
        contacts.andExpect(status().isNotFound());
        delete.andExpect(status().isNotFound());
    }

    @Test
    void given_viewerAndScopedKey_when_writingAudiences_then_forbidden() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID id = createAudience(owner, "pro", PRO);
        Api.Session viewer = people.join(owner, "viewer@example.com", "VIEWER");
        String audiencesOnly = api.apiKey(owner, "audiences:read");

        // WHEN
        ResultActions viewerPost =
                mvc.perform(
                        viewer.post("/api/v1/audiences")
                                .content(json("key", "x", "name", "X", "definition", Map.of())));
        ResultActions viewerDelete = mvc.perform(viewer.delete("/api/v1/audiences/{id}", id));
        ResultActions viewerEstimate =
                mvc.perform(
                        viewer.post("/api/v1/audiences/estimate")
                                .content(json("definition", Map.of())));
        ResultActions keyContacts =
                mvc.perform(Api.keyGet(audiencesOnly, "/api/v1/audiences/{id}/contacts", id));
        ResultActions keyGet = mvc.perform(Api.keyGet(audiencesOnly, "/api/v1/audiences/{id}", id));

        // THEN
        viewerPost.andExpect(status().isForbidden());
        viewerDelete.andExpect(status().isForbidden());
        viewerEstimate.andExpect(status().isOk());
        keyContacts.andExpect(status().isForbidden());
        keyGet.andExpect(status().isOk());
    }

    /** One eligible pro, one unsubscribed pro, one suppressed pro and one eligible free. */
    private void seedContacts(Api.Session owner) throws Exception {
        contact(
                owner,
                json(
                        "email",
                        "pro@example.com",
                        "subscribed",
                        true,
                        "attributes",
                        Map.of("plan", "pro")));
        contact(
                owner,
                json(
                        "email",
                        "unsub@example.com",
                        "subscribed",
                        false,
                        "attributes",
                        Map.of("plan", "pro")));
        contact(
                owner,
                json(
                        "email",
                        "bounced@example.com",
                        "subscribed",
                        true,
                        "attributes",
                        Map.of("plan", "pro")));
        contact(
                owner,
                json(
                        "email",
                        "free@example.com",
                        "subscribed",
                        true,
                        "attributes",
                        Map.of("plan", "free")));
        mvc.perform(
                        owner.post("/api/v1/suppressions")
                                .content(json("email", "bounced@example.com", "reason", "MANUAL")))
                .andExpect(status().isCreated());
    }

    private void contact(Api.Session owner, String body) throws Exception {
        mvc.perform(owner.post("/api/v1/contacts").content(body)).andExpect(status().isCreated());
    }

    private UUID createAudience(Api.Session owner, String key, Map<String, Object> definition)
            throws Exception {
        return Bodies.id(
                mvc.perform(
                                owner.post("/api/v1/audiences")
                                        .content(
                                                json(
                                                        "key",
                                                        key,
                                                        "name",
                                                        key,
                                                        "definition",
                                                        definition)))
                        .andExpect(status().isCreated()));
    }
}
