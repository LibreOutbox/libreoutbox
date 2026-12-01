// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class CampaignApiIntegrationTest extends CampaignTestBase {

    @Test
    void given_validRequest_when_create_then_draftWithDefaultsIsReturned() throws Exception {
        // GIVEN
        Fixture fixture = fixture();

        // WHEN
        ResultActions created =
                createCampaign(
                        fixture.owner(),
                        "name",
                        " November newsletter ",
                        "templateId",
                        fixture.templateId(),
                        "audienceId",
                        fixture.audienceId(),
                        "data",
                        Map.of("offer", "10% off"));

        // THEN
        created.andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("November newsletter"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.templateKey").value("news"))
                .andExpect(jsonPath("$.templateRevisionId").doesNotExist())
                .andExpect(jsonPath("$.maxSendsPerMinute").value(60))
                .andExpect(jsonPath("$.guardrails.maxHardBounceRate").value(0.05))
                .andExpect(jsonPath("$.guardrails.maxComplaintRate").value(0.003))
                .andExpect(jsonPath("$.guardrails.minimumSubmitted").value(100))
                .andExpect(jsonPath("$.data.offer").value("10% off"))
                .andExpect(jsonPath("$.createdBy").isNotEmpty());
        mvc.perform(fixture.owner().get("/api/v1/campaigns?status=DRAFT"))
                .andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(fixture.owner().get("/api/v1/campaigns?status=SENDING"))
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void given_unusableReferences_when_create_then_fieldErrorsAreReturned() throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        Api.Session owner = fixture.owner();
        String transactional =
                publishedTemplate(owner, "receipt", "TRANSACTIONAL", "Receipt", "<p>Hi</p>");
        String unpublished =
                template(
                        owner,
                        "draft",
                        "MARKETING",
                        "Draft",
                        "<a href=\"{{unsubscribeUrl}}\">u</a>");
        UUID archived = audience(owner, "old", EVERYONE);
        mvc.perform(
                        owner.patch("/api/v1/audiences/{id}", archived)
                                .content(Bodies.json("archived", true)))
                .andExpect(status().isOk());

        // WHEN
        ResultActions notMarketing = create(fixture, "templateId", transactional);
        ResultActions notPublished = create(fixture, "templateId", unpublished);
        ResultActions missingTemplate = create(fixture, "templateId", UUID.randomUUID());
        ResultActions missingAudience = create(fixture, "audienceId", UUID.randomUUID());
        ResultActions archivedAudience = create(fixture, "audienceId", archived);
        ResultActions missingProvider = create(fixture, "providerId", UUID.randomUUID());

        // THEN
        expectFieldError(notMarketing, "templateId", "NOT_MARKETING");
        expectFieldError(notPublished, "templateId", "NOT_PUBLISHED");
        expectFieldError(missingTemplate, "templateId", "NOT_FOUND");
        expectFieldError(missingAudience, "audienceId", "NOT_FOUND");
        expectFieldError(archivedAudience, "audienceId", "ARCHIVED");
        expectFieldError(missingProvider, "providerId", "UNAVAILABLE");
    }

    @Test
    void given_invalidFields_when_create_then_validationErrors() throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        Map<String, Object> deep = new HashMap<>();
        Map<String, Object> current = deep;

        for (int level = 0; level < 10; level++) {
            Map<String, Object> next = new HashMap<>();
            current.put("n", next);
            current = next;
        }

        // WHEN
        ResultActions tooFast = create(fixture, "maxSendsPerMinute", 600_001);
        ResultActions tooSlow = create(fixture, "maxSendsPerMinute", 0);
        ResultActions badRate = create(fixture, "guardrails", Map.of("maxHardBounceRate", 1.5));
        ResultActions tooDeep = create(fixture, "data", deep);
        ResultActions noName =
                createCampaign(
                        fixture.owner(),
                        "templateId",
                        fixture.templateId(),
                        "audienceId",
                        fixture.audienceId());

        // THEN
        expectFieldError(tooFast, "maxSendsPerMinute", "RANGE");
        expectFieldError(tooSlow, "maxSendsPerMinute", "RANGE");
        expectFieldError(badRate, "guardrails.maxHardBounceRate", "RANGE");
        expectFieldError(tooDeep, "data", "INVALID");
        expectFieldError(noName, "name", "REQUIRED");
    }

    @Test
    void given_draft_when_update_then_changesAreApplied() throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        UUID id = campaign(fixture);
        String provider = smtpProvider(fixture.owner());

        // WHEN
        ResultActions updated =
                mvc.perform(
                        fixture.owner()
                                .patch("/api/v1/campaigns/{id}", id)
                                .content(
                                        Bodies.json(
                                                "name",
                                                "December",
                                                "providerId",
                                                provider,
                                                "data",
                                                Map.of("offer", "free"),
                                                "maxSendsPerMinute",
                                                5,
                                                "guardrails",
                                                Map.of("minimumSubmitted", 10))));

        // THEN
        updated.andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("December"))
                .andExpect(jsonPath("$.providerId").value(provider))
                .andExpect(jsonPath("$.data.offer").value("free"))
                .andExpect(jsonPath("$.maxSendsPerMinute").value(5))
                .andExpect(jsonPath("$.guardrails.minimumSubmitted").value(10))
                .andExpect(jsonPath("$.guardrails.maxHardBounceRate").value(0.05));
        mvc.perform(
                        fixture.owner()
                                .patch("/api/v1/campaigns/{id}", id)
                                .content(Bodies.json("useDefaultProvider", true)))
                .andExpect(jsonPath("$.providerId").doesNotExist());
        mvc.perform(
                        fixture.owner()
                                .patch("/api/v1/campaigns/{id}", id)
                                .content(
                                        Bodies.json(
                                                "useDefaultProvider",
                                                true,
                                                "providerId",
                                                provider)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("useDefaultProvider"));
    }

    @Test
    void given_scheduledCampaign_when_update_then_returnsToDraftWithoutPins() throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        contact(fixture.owner(), "ada@example.com", true);
        UUID id = campaign(fixture);
        mvc.perform(
                        fixture.owner()
                                .post("/api/v1/campaigns/{id}/launch", id)
                                .content(
                                        Bodies.json(
                                                "expectedRecipients",
                                                1,
                                                "scheduledAt",
                                                "2099-01-01T00:00:00Z")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SCHEDULED"));

        // WHEN
        ResultActions updated =
                mvc.perform(
                        fixture.owner()
                                .patch("/api/v1/campaigns/{id}", id)
                                .content(Bodies.json("name", "Renamed")));

        // THEN
        updated.andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.templateRevisionId").doesNotExist())
                .andExpect(jsonPath("$.scheduledAt").doesNotExist())
                .andExpect(jsonPath("$.expectedRecipients").doesNotExist());
    }

    @Test
    void given_campaignsInEveryStatus_when_lifecycleActions_then_onlyAllowedTransitionsSucceed()
            throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        Api.Session owner = fixture.owner();
        contact(owner, "ada@example.com", true);
        UUID draft = campaign(fixture);
        UUID sending = campaign(fixture);
        launchOk(owner, sending, 1);

        // WHEN
        ResultActions pauseDraft = mvc.perform(owner.post("/api/v1/campaigns/{id}/pause", draft));
        ResultActions resumeDraft = mvc.perform(owner.post("/api/v1/campaigns/{id}/resume", draft));
        ResultActions cancelDraft = mvc.perform(owner.post("/api/v1/campaigns/{id}/cancel", draft));
        ResultActions editSending =
                mvc.perform(
                        owner.patch("/api/v1/campaigns/{id}", sending)
                                .content(Bodies.json("name", "x")));
        ResultActions deleteSending = mvc.perform(owner.delete("/api/v1/campaigns/{id}", sending));
        ResultActions relaunch = launch(owner, sending, 1);
        ResultActions resumeSending =
                mvc.perform(owner.post("/api/v1/campaigns/{id}/resume", sending));
        ResultActions pause = mvc.perform(owner.post("/api/v1/campaigns/{id}/pause", sending));
        ResultActions pauseAgain = mvc.perform(owner.post("/api/v1/campaigns/{id}/pause", sending));
        ResultActions resume =
                mvc.perform(
                        owner.post("/api/v1/campaigns/{id}/resume", sending)
                                .content(
                                        Bodies.json(
                                                "guardrails", Map.of("maxHardBounceRate", 0.1))));
        ResultActions cancel = mvc.perform(owner.post("/api/v1/campaigns/{id}/cancel", sending));
        ResultActions cancelAgain =
                mvc.perform(owner.post("/api/v1/campaigns/{id}/cancel", sending));
        ResultActions resumeCancelled =
                mvc.perform(owner.post("/api/v1/campaigns/{id}/resume", sending));
        ResultActions deleteDraft = mvc.perform(owner.delete("/api/v1/campaigns/{id}", draft));

        // THEN
        pauseDraft.andExpect(status().isConflict());
        resumeDraft.andExpect(status().isConflict());
        cancelDraft.andExpect(status().isConflict());
        editSending.andExpect(status().isConflict());
        deleteSending.andExpect(status().isConflict());
        relaunch.andExpect(status().isConflict());
        resumeSending.andExpect(status().isConflict());
        pause.andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAUSED"))
                .andExpect(jsonPath("$.pauseReason").value("MANUAL"));
        pauseAgain.andExpect(status().isConflict());
        resume.andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SENDING"))
                .andExpect(jsonPath("$.pauseReason").doesNotExist())
                .andExpect(jsonPath("$.guardrails.maxHardBounceRate").value(0.1));
        cancel.andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.completedAt").isNotEmpty());
        cancelAgain.andExpect(status().isConflict());
        resumeCancelled.andExpect(status().isConflict());
        deleteDraft.andExpect(status().isNoContent());
        mvc.perform(owner.get("/api/v1/campaigns/{id}", draft)).andExpect(status().isNotFound());
        assertThat(
                        jdbc.queryForList(
                                "select action from libreoutbox.audit_events where target_id = ?",
                                String.class,
                                sending.toString()))
                .contains(
                        "campaign.launched",
                        "campaign.paused",
                        "campaign.resumed",
                        "campaign.cancelled");
    }

    @Test
    void given_campaignOfOtherWorkspace_when_accessing_then_notFound() throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        UUID id = campaign(fixture);
        Api.Session other = fixture.owner().inWorkspace(secondWorkspace(fixture.owner()));

        // WHEN
        List<ResultActions> results =
                List.of(
                        mvc.perform(other.get("/api/v1/campaigns/{id}", id)),
                        mvc.perform(
                                other.patch("/api/v1/campaigns/{id}", id)
                                        .content(Bodies.json("name", "Hijacked"))),
                        mvc.perform(other.delete("/api/v1/campaigns/{id}", id)),
                        mvc.perform(
                                other.post("/api/v1/campaigns/{id}/test", id)
                                        .content(Bodies.json("emails", List.of("me@example.com")))),
                        launch(other, id, 1),
                        mvc.perform(other.post("/api/v1/campaigns/{id}/pause", id)),
                        mvc.perform(other.post("/api/v1/campaigns/{id}/resume", id)),
                        mvc.perform(other.post("/api/v1/campaigns/{id}/cancel", id)),
                        mvc.perform(other.get("/api/v1/campaigns/{id}/report", id)),
                        mvc.perform(other.get("/api/v1/campaigns/{id}/recipients", id)));

        // THEN
        for (ResultActions result : results) {
            result.andExpect(status().isNotFound());
        }

        mvc.perform(other.get("/api/v1/campaigns"))
                .andExpect(jsonPath("$.items.length()").value(0));
        createCampaign(
                        other,
                        "name",
                        "x",
                        "templateId",
                        fixture.templateId(),
                        "audienceId",
                        fixture.audienceId())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_FOUND"));
    }

    @Test
    void given_viewerEditorAndScopedKeys_when_usingCampaigns_then_permissionsAreEnforced()
            throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        contact(fixture.owner(), "ada@example.com", true);
        UUID id = campaign(fixture);
        Api.Session viewer = people.join(fixture.owner(), "viewer@example.com", "VIEWER");
        Api.Session editor = people.join(fixture.owner(), "editor@example.com", "EDITOR");
        String readOnly = api.apiKey(fixture.owner(), "campaigns:read");
        String writer = api.apiKey(fixture.owner(), "campaigns:read", "campaigns:write");

        // WHEN
        ResultActions viewerGet = mvc.perform(viewer.get("/api/v1/campaigns/{id}", id));
        ResultActions viewerReport = mvc.perform(viewer.get("/api/v1/campaigns/{id}/report", id));
        ResultActions viewerRecipients =
                mvc.perform(viewer.get("/api/v1/campaigns/{id}/recipients", id));
        ResultActions viewerCreate =
                createCampaign(
                        viewer,
                        "name",
                        "x",
                        "templateId",
                        fixture.templateId(),
                        "audienceId",
                        fixture.audienceId());
        ResultActions viewerLaunch = launch(viewer, id, 1);
        ResultActions viewerDelete = mvc.perform(viewer.delete("/api/v1/campaigns/{id}", id));
        ResultActions keyRecipients =
                mvc.perform(Api.keyGet(readOnly, "/api/v1/campaigns/{id}/recipients", id));
        ResultActions keyCreate =
                mvc.perform(
                        Api.keyPost(readOnly, "/api/v1/campaigns")
                                .content(
                                        Bodies.json(
                                                "name",
                                                "x",
                                                "templateId",
                                                fixture.templateId(),
                                                "audienceId",
                                                fixture.audienceId())));
        ResultActions writerLaunch =
                mvc.perform(
                        Api.keyPost(writer, "/api/v1/campaigns/{id}/launch", id)
                                .content(Bodies.json("expectedRecipients", 1)));
        ResultActions writerPause =
                mvc.perform(Api.keyPost(writer, "/api/v1/campaigns/{id}/pause", id));
        ResultActions writerTest =
                mvc.perform(
                        Api.keyPost(writer, "/api/v1/campaigns/{id}/test", id)
                                .content(Bodies.json("emails", List.of("me@example.com"))));
        ResultActions editorLaunch = launch(editor, id, 1);

        // THEN
        viewerGet.andExpect(status().isOk());
        viewerReport.andExpect(status().isOk());
        viewerRecipients.andExpect(status().isOk());
        viewerCreate.andExpect(status().isForbidden());
        viewerLaunch.andExpect(status().isForbidden());
        viewerDelete.andExpect(status().isForbidden());
        keyRecipients.andExpect(status().isForbidden());
        keyCreate.andExpect(status().isForbidden());
        writerLaunch.andExpect(status().isForbidden());
        writerPause.andExpect(status().isForbidden());
        writerTest.andExpect(status().isForbidden());
        editorLaunch.andExpect(status().isOk());
    }

    @Test
    void given_testAddresses_when_test_then_contactsGetQueuedTestMessagesOthersAnImmediateCopy()
            throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        UUID ada = contact(fixture.owner(), "ada@example.com", true);
        UUID id = campaign(fixture, "data", Map.of("offer", "Half price"));

        // WHEN
        ResultActions result =
                mvc.perform(
                        fixture.owner()
                                .post("/api/v1/campaigns/{id}/test", id)
                                .content(
                                        Bodies.json(
                                                "emails",
                                                List.of(
                                                        "ADA@example.com",
                                                        "ada@example.com",
                                                        "me@example.com"))));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.results.length()").value(2))
                .andExpect(jsonPath("$.results[0].email").value("ada@example.com"))
                .andExpect(jsonPath("$.results[0].contactId").value(ada.toString()))
                .andExpect(jsonPath("$.results[0].status").value("QUEUED"))
                .andExpect(jsonPath("$.results[1].status").value("SENT"))
                .andExpect(jsonPath("$.results[1].contactId").doesNotExist());
        String messageId = (String) firstResult(result).get("messageId");
        mvc.perform(fixture.owner().get("/api/v1/messages/{id}", messageId))
                .andExpect(jsonPath("$.origin").value("TEST"))
                .andExpect(jsonPath("$.campaignId").doesNotExist())
                .andExpect(jsonPath("$.status").value("QUEUED"));
        assertThat(SMTP.getReceivedMessages()).hasSize(1);
        assertThat(SMTP.getReceivedMessages()[0].getSubject()).isEqualTo("[Test] News");
        mvc.perform(fixture.owner().get("/api/v1/campaigns/{id}/report", id))
                .andExpect(jsonPath("$.queued").value(0))
                .andExpect(jsonPath("$.sent").value(0));
    }

    @Test
    void given_invalidTestRequests_when_test_then_rejected() throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        UUID id = campaign(fixture);
        List<String> eleven =
                IntStream.range(0, 11).mapToObj(index -> "a" + index + "@example.com").toList();

        // WHEN
        ResultActions tooMany = test(fixture, id, eleven);
        ResultActions empty = test(fixture, id, Collections.emptyList());
        ResultActions invalid = test(fixture, id, List.of("not-an-email"));

        // THEN
        tooMany.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].code").value("LENGTH"));
        empty.andExpect(status().isBadRequest());
        invalid.andExpect(status().isBadRequest());
    }

    @Test
    void given_unpublishedTemplateOrNoProvider_when_test_then_preconditionFailed()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String templateId = publishedTemplate(owner, "news", "MARKETING", "News", NEWS_HTML);
        UUID audienceId = audience(owner, "all", EVERYONE);
        Fixture fixture = new Fixture(owner, templateId, audienceId);
        UUID id = campaign(fixture);

        // WHEN
        ResultActions noProvider = test(fixture, id, List.of("me@example.com"));
        mvc.perform(owner.delete("/api/v1/templates/{id}", templateId));
        ResultActions noTemplate = test(fixture, id, List.of("me@example.com"));

        // THEN
        noProvider
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.error.code").value("PRECONDITION_FAILED"));
        noTemplate.andExpect(status().isPreconditionFailed());
    }

    @Test
    void given_audienceChanged_when_launchWithStaleEstimate_then_preconditionFailedWithCount()
            throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        contacts(fixture.owner(), 3);
        UUID id = campaign(fixture);

        // WHEN
        ResultActions stale = launch(fixture.owner(), id, 2);

        // THEN
        stale.andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.error.code").value("PRECONDITION_FAILED"))
                .andExpect(jsonPath("$.error.message").value(containsString("3 eligible")));
        assertThat(statusOf(fixture.owner(), id)).isEqualTo("DRAFT");
    }

    @Test
    void given_unusableReferencesAtLaunch_when_launch_then_preconditionFailed() throws Exception {
        // GIVEN
        Fixture fixture = fixture();
        Api.Session owner = fixture.owner();
        UUID empty = campaign(fixture);
        contact(owner, "ada@example.com", true);
        UUID archivedAudience = campaign(fixture);
        UUID deletedTemplate = campaign(fixture);
        mvc.perform(
                        owner.patch("/api/v1/audiences/{id}", fixture.audienceId())
                                .content(Bodies.json("archived", true)))
                .andExpect(status().isOk());

        // WHEN
        ResultActions noAudience = launch(owner, archivedAudience, 1);
        mvc.perform(
                        owner.patch("/api/v1/audiences/{id}", fixture.audienceId())
                                .content(Bodies.json("archived", false)))
                .andExpect(status().isOk());
        jdbc.update("delete from libreoutbox.contacts");
        ResultActions nobody = launch(owner, empty, 0);
        mvc.perform(owner.delete("/api/v1/templates/{id}", fixture.templateId()));
        ResultActions noTemplate = launch(owner, deletedTemplate, 0);

        // THEN
        noAudience
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.error.message").value(containsString("audience")));
        nobody.andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.error.message").value(containsString("no eligible")));
        noTemplate
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.error.message").value(containsString("template")));
    }

    @Test
    void given_noDefaultProvider_when_launch_then_preconditionFailed() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String templateId = publishedTemplate(owner, "news", "MARKETING", "News", NEWS_HTML);
        Fixture fixture = new Fixture(owner, templateId, audience(owner, "all", EVERYONE));
        contact(owner, "ada@example.com", true);
        UUID id = campaign(fixture);

        // WHEN
        ResultActions result = launch(owner, id, 1);

        // THEN
        result.andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.error.message").value(containsString("provider")));
    }

    private ResultActions create(Fixture fixture, String key, Object value) throws Exception {
        return createCampaign(
                fixture.owner(),
                "name",
                "N",
                "templateId",
                key.equals("templateId") ? value : fixture.templateId(),
                "audienceId",
                key.equals("audienceId") ? value : fixture.audienceId(),
                key,
                value);
    }

    private ResultActions test(Fixture fixture, UUID id, List<String> emails) throws Exception {
        return mvc.perform(
                fixture.owner()
                        .post("/api/v1/campaigns/{id}/test", id)
                        .content(Bodies.json("emails", emails)));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> firstResult(ResultActions result) throws Exception {
        return ((List<Map<String, Object>>) Bodies.read(result).get("results")).getFirst();
    }

    private static void expectFieldError(ResultActions result, String field, String code)
            throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fields[0].field").value(field))
                .andExpect(jsonPath("$.error.fields[0].code").value(code));
    }
}
