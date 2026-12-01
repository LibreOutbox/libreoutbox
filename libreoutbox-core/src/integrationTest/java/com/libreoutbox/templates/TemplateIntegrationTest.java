// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.IntegrationTest;
import com.libreoutbox.templates.model.RenderedEmail;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.model.TemplateSummary;
import com.libreoutbox.templates.service.TemplateRenderingService;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class TemplateIntegrationTest extends IntegrationTest {

    @RegisterExtension
    static final GreenMailExtension SMTP =
            new GreenMailExtension(ServerSetupTest.SMTP.dynamicPort());

    @Autowired private TemplateRenderingService rendering;

    @Test
    void given_editor_when_createTemplate_then_draftIsReturnedUnpublished() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Api.Session editor = people.join(owner, "editor@example.com", "EDITOR");

        // WHEN
        ResultActions result =
                mvc.perform(
                        editor.post("/api/v1/templates").content(Json.write(welcome("welcome"))));

        // THEN
        result.andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value("welcome"))
                .andExpect(jsonPath("$.category").value("TRANSACTIONAL"))
                .andExpect(jsonPath("$.publishedRevision").value(nullValue()))
                .andExpect(jsonPath("$.hasUnpublishedChanges").value(true))
                .andExpect(jsonPath("$.text").value(nullValue()));
    }

    @Test
    void given_draft_when_publishTwiceAndChange_then_revisionsAreNumberedAndIdenticalPublishIsNoop()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, welcome("welcome"));

        // WHEN
        mvc.perform(owner.post("/api/v1/templates/{id}/publish", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publishedRevision").value(1))
                .andExpect(jsonPath("$.hasUnpublishedChanges").value(false));
        mvc.perform(owner.post("/api/v1/templates/{id}/publish", id))
                .andExpect(jsonPath("$.publishedRevision").value(1));
        mvc.perform(
                        owner.patch("/api/v1/templates/{id}", id)
                                .content(Json.write(Map.of("subject", "Hello again"))))
                .andExpect(jsonPath("$.hasUnpublishedChanges").value(true));
        ResultActions second = mvc.perform(owner.post("/api/v1/templates/{id}/publish", id));

        // THEN
        second.andExpect(jsonPath("$.publishedRevision").value(2))
                .andExpect(jsonPath("$.hasUnpublishedChanges").value(false));
        String revisions =
                mvc.perform(owner.get("/api/v1/templates/{id}/revisions", id))
                        .andExpect(jsonPath("$.items.length()").value(2))
                        .andExpect(jsonPath("$.items[0].revision").value(2))
                        .andExpect(jsonPath("$.items[0].subject").value("Hello again"))
                        .andExpect(jsonPath("$.items[0].html").doesNotExist())
                        .andExpect(jsonPath("$.items[1].revision").value(1))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String firstRevisionId =
                (String)
                        ((Map<?, ?>) ((List<?>) Json.readMap(revisions).get("items")).get(1))
                                .get("id");
        mvc.perform(owner.get("/api/v1/templates/{id}/revisions/{revisionId}", id, firstRevisionId))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.subject")
                                .value("Welcome, {{default contact.attributes.firstName \"\"}}!"))
                .andExpect(jsonPath("$.html").value(containsString("<p>Hi")));
    }

    @Test
    void given_onlyNameChanged_when_publish_then_noNewRevisionIsCreated() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, welcome("welcome"));
        mvc.perform(owner.post("/api/v1/templates/{id}/publish", id));
        mvc.perform(
                owner.patch("/api/v1/templates/{id}", id)
                        .content(Json.write(Map.of("name", "Renamed only"))));

        // WHEN
        ResultActions result = mvc.perform(owner.post("/api/v1/templates/{id}/publish", id));

        // THEN
        result.andExpect(jsonPath("$.publishedRevision").value(1))
                .andExpect(jsonPath("$.name").value("Renamed only"));
    }

    @Test
    void given_syntaxErrorAndUnknownPartial_when_create_then_fieldErrorsWithPositions()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> request = welcome("broken");
        request.put("html", "<p>ok</p>\n<p>{{#if data.items}}\n</p>");
        request.put("text", "{{>secrets}}");

        // WHEN
        ResultActions result =
                mvc.perform(owner.post("/api/v1/templates").content(Json.write(request)));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("html"))
                .andExpect(jsonPath("$.error.fields[0].code").value("TEMPLATE_SYNTAX_ERROR"))
                .andExpect(jsonPath("$.error.fields[0].line").isNumber())
                .andExpect(jsonPath("$.error.fields[1].field").value("text"))
                .andExpect(jsonPath("$.error.fields[1].code").value("TEMPLATE_PARTIAL_NOT_FOUND"))
                .andExpect(jsonPath("$.error.fields[1].line").value(1))
                .andExpect(jsonPath("$.error.fields[1].column").value(1));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "<p>{{{data.html}}}</p>|TEMPLATE_UNESCAPED_OUTPUT",
                "<a href={{data.url}}>x</a>|TEMPLATE_VARIABLE_IN_UNQUOTED_ATTRIBUTE",
                "<p onclick=\"{{data.x}}\">x</p>|TEMPLATE_VARIABLE_IN_EVENT_HANDLER",
                "<p>{{data.__proto__}}</p>|TEMPLATE_FORBIDDEN_PROPERTY",
                "{{#data.items}}x{{/data.items}}|TEMPLATE_UNKNOWN_HELPER"
            })
    void given_unsafeOrUnsupportedSyntax_when_create_then_theRendererCodeIsReturned(
            String html, String code) throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> request = welcome("unsafe");
        request.put("html", html);

        // WHEN
        ResultActions result =
                mvc.perform(owner.post("/api/v1/templates").content(Json.write(request)));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("html"))
                .andExpect(jsonPath("$.error.fields[0].code").value(code));
    }

    @Test
    void given_savedTemplate_when_get_then_referencedVariablesAreStored() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> request = welcome("vars");
        request.put("html", "{{#each data.items}}<p>{{name}}</p>{{/each}}{{workspace.name}}");
        String id = create(owner, request);

        // WHEN
        ResultActions result = mvc.perform(owner.get("/api/v1/templates/{id}", id));

        // THEN
        result.andExpect(
                        jsonPath(
                                "$.variables",
                                hasItems("data.items", "data.items[].name", "workspace.name")))
                .andExpect(jsonPath("$.partials").isEmpty());
    }

    @Test
    void given_strictVariable_when_previewWithoutIt_then_missingVariableIsReported()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> request = welcome("strict");
        request.put("html", "<p>Order {{data.orderId}}</p>");
        String id = create(owner, request);

        // WHEN
        ResultActions result =
                mvc.perform(owner.post("/api/v1/templates/{id}/preview", id).content("{}"));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("template"))
                .andExpect(jsonPath("$.error.fields[0].code").value("RENDER_MISSING_VARIABLE"));
    }

    @Test
    void given_unsafeLinkInData_when_preview_then_theLinkIsRemoved() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> request = welcome("links");
        request.put("html", "<a href=\"{{data.url}}\">Open</a>");
        String id = create(owner, request);

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/templates/{id}/preview", id)
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "data",
                                                        Map.of("url", "javascript:alert(1)")))));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.html").value(not(containsString("javascript"))))
                .andExpect(jsonPath("$.html").value(containsString(">Open</a>")));
    }

    @Test
    void given_marketingTemplateWithoutUnsubscribeUrl_when_create_then_rejected() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> request = welcome("news");
        request.put("category", "MARKETING");

        // WHEN
        ResultActions result =
                mvc.perform(owner.post("/api/v1/templates").content(Json.write(request)));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].code").value("UNSUBSCRIBE_URL_REQUIRED"));
    }

    @Test
    void given_transactionalTemplate_when_switchToMarketingWithoutLink_then_rejected()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, welcome("welcome"));

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.patch("/api/v1/templates/{id}", id)
                                .content(Json.write(Map.of("category", "MARKETING"))));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].code").value("UNSUBSCRIBE_URL_REQUIRED"));
    }

    @Test
    void given_oversizedHtml_when_create_then_lengthError() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> request = welcome("big");
        request.put("html", "x".repeat(512 * 1024 + 1));

        // WHEN
        ResultActions result =
                mvc.perform(owner.post("/api/v1/templates").content(Json.write(request)));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("html"))
                .andExpect(jsonPath("$.error.fields[0].code").value("LENGTH"));
    }

    @Test
    void given_duplicateKey_when_create_then_conflict() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        create(owner, welcome("welcome"));

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/templates").content(Json.write(welcome("welcome"))));

        // THEN
        result.andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.fields[0].code").value("DUPLICATE"));
    }

    @Test
    void given_draft_when_preview_then_rendersSampleDataWithEscaping() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> request = welcome("welcome");
        request.put(
                "html",
                "<p>Hi {{default contact.attributes.firstName \"\"}} from {{workspace.name}}</p><p>{{default data.note \"\"}}</p>");
        String id = create(owner, request);

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/templates/{id}/preview", id)
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "data",
                                                                Map.of(
                                                                        "note",
                                                                        "<img src=x onerror=alert(1)>"),
                                                        "contact",
                                                                Map.of(
                                                                        "attributes",
                                                                        Map.of(
                                                                                "firstName",
                                                                                "Ada"))))));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("Welcome, Ada!"))
                .andExpect(jsonPath("$.html").value(containsString("Hi Ada from Acme")))
                .andExpect(jsonPath("$.html").value(containsString("&lt;img src&#x3D;x")))
                .andExpect(jsonPath("$.text").value(containsString("Hi Ada from Acme")));
    }

    @Test
    void given_existingContact_when_previewWithContactId_then_rendersItsAttributes()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, welcome("welcome"));
        String contactId = contactWithFirstName(owner, "Grace");

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/templates/{id}/preview", id)
                                .content(Json.write(Map.of("contactId", contactId))));

        // THEN
        result.andExpect(status().isOk()).andExpect(jsonPath("$.subject").value("Welcome, Grace!"));
    }

    @Test
    void given_contactIdOfOtherWorkspaceOrCombinedWithSample_when_preview_then_rejected()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String contactId = contactWithFirstName(owner, "Grace");
        Api.Session other = owner.inWorkspace(secondWorkspace(owner));
        String id = create(other, welcome("welcome"));
        String ownId = create(owner, welcome("welcome"));

        // WHEN
        ResultActions crossWorkspace =
                mvc.perform(
                        other.post("/api/v1/templates/{id}/preview", id)
                                .content(Json.write(Map.of("contactId", contactId))));
        ResultActions combined =
                mvc.perform(
                        owner.post("/api/v1/templates/{id}/preview", ownId)
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "contactId",
                                                        contactId,
                                                        "contact",
                                                        Map.of("email", "a@example.com")))));

        // THEN
        crossWorkspace.andExpect(status().isNotFound());
        combined.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("contactId"));
    }

    @Test
    void given_existingContact_when_testTemplateWithContactId_then_sendsWithItsAttributes()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        createProvider(owner);
        String id = create(owner, welcome("welcome"));
        String contactId = contactWithFirstName(owner, "Grace");

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/templates/{id}/test", id)
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "to",
                                                        "me@example.com",
                                                        "contactId",
                                                        contactId))));

        // THEN
        result.andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        assertThat(SMTP.getReceivedMessages()[0].getSubject()).isEqualTo("[Test] Welcome, Grace!");
    }

    @Test
    void given_defaultProvider_when_testTemplate_then_sendsMarkedDraftThroughIt() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        createProvider(owner);
        String id = create(owner, welcome("welcome"));

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/templates/{id}/test", id)
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "to", "me@example.com",
                                                        "data", Map.of(),
                                                        "contact",
                                                                Map.of(
                                                                        "attributes",
                                                                        Map.of(
                                                                                "firstName",
                                                                                "Ada"))))));

        // THEN
        result.andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        assertThat(SMTP.getReceivedMessages()).hasSize(1);
        assertThat(SMTP.getReceivedMessages()[0].getSubject()).isEqualTo("[Test] Welcome, Ada!");
    }

    @Test
    void given_noProvider_when_testTemplate_then_preconditionFailed() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, welcome("welcome"));

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/templates/{id}/test", id)
                                .content(Json.write(Map.of("to", "me@example.com"))));

        // THEN
        result.andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.error.code").value("PRECONDITION_FAILED"));
    }

    @Test
    void given_permissions_when_callingEndpoints_then_eachOperationRequiresItsPermission()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, welcome("welcome"));
        Api.Session viewer = people.join(owner, "viewer@example.com", "VIEWER");
        String readKey = api.apiKey(owner, "templates:read");

        // WHEN
        ResultActions viewerRead = mvc.perform(viewer.get("/api/v1/templates/{id}", id));
        ResultActions viewerPreview =
                mvc.perform(viewer.post("/api/v1/templates/{id}/preview", id).content("{}"));
        ResultActions viewerWrite =
                mvc.perform(
                        viewer.patch("/api/v1/templates/{id}", id)
                                .content(Json.write(Map.of("name", "x"))));
        ResultActions viewerPublish =
                mvc.perform(viewer.post("/api/v1/templates/{id}/publish", id));
        ResultActions keyTest =
                mvc.perform(
                        Api.keyPost(readKey, "/api/v1/templates/{id}/test", id)
                                .content(Json.write(Map.of("to", "a@example.com"))));
        ResultActions keyDelete =
                mvc.perform(
                        Api.withKey(
                                MockMvcRequestBuilders.delete("/api/v1/templates/{id}", id),
                                readKey));

        // THEN
        viewerRead.andExpect(status().isOk());
        viewerPreview.andExpect(status().isOk());
        viewerWrite.andExpect(status().isForbidden());
        viewerPublish.andExpect(status().isForbidden());
        keyTest.andExpect(status().isForbidden());
        keyDelete.andExpect(status().isForbidden());
    }

    @Test
    void given_keyWithoutContactsRead_when_previewOrTestWithContactId_then_forbidden()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        createProvider(owner);
        String id = create(owner, welcome("welcome"));
        String contactId = contactWithFirstName(owner, "Grace");
        String key = api.apiKey(owner, "templates:read", "messages:send");
        String fullKey = api.apiKey(owner, "templates:read", "messages:send", "contacts:read");

        // WHEN
        ResultActions preview =
                mvc.perform(
                        Api.keyPost(key, "/api/v1/templates/{id}/preview", id)
                                .content(Json.write(Map.of("contactId", contactId))));
        ResultActions test =
                mvc.perform(
                        Api.keyPost(key, "/api/v1/templates/{id}/test", id)
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "to",
                                                        "me@example.com",
                                                        "contactId",
                                                        contactId))));
        ResultActions sample =
                mvc.perform(
                        Api.keyPost(key, "/api/v1/templates/{id}/preview", id)
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "contact",
                                                        Map.of(
                                                                "email",
                                                                "ada@example.com",
                                                                "attributes",
                                                                Map.of("firstName", "Ada"))))));
        ResultActions allowed =
                mvc.perform(
                        Api.keyPost(fullKey, "/api/v1/templates/{id}/preview", id)
                                .content(Json.write(Map.of("contactId", contactId))));

        // THEN
        preview.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        test.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        assertThat(SMTP.getReceivedMessages()).isEmpty();
        sample.andExpect(status().isOk());
        allowed.andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("Welcome, Grace!"));
    }

    @Test
    void given_templateInAnotherWorkspace_when_accessing_then_notFound() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, welcome("welcome"));
        UUID otherWorkspace = secondWorkspace(owner);
        Api.Session other = owner.inWorkspace(otherWorkspace);

        // WHEN
        ResultActions get = mvc.perform(other.get("/api/v1/templates/{id}", id));
        ResultActions publish = mvc.perform(other.post("/api/v1/templates/{id}/publish", id));
        ResultActions preview =
                mvc.perform(other.post("/api/v1/templates/{id}/preview", id).content("{}"));
        ResultActions revisions = mvc.perform(other.get("/api/v1/templates/{id}/revisions", id));
        ResultActions delete = mvc.perform(other.delete("/api/v1/templates/{id}", id));

        // THEN
        get.andExpect(status().isNotFound());
        publish.andExpect(status().isNotFound());
        preview.andExpect(status().isNotFound());
        revisions.andExpect(status().isNotFound());
        delete.andExpect(status().isNotFound());
        assertThat(rendering.findByKey(otherWorkspace, "welcome")).isEmpty();
    }

    @Test
    void given_publishedTemplate_when_renderingServiceRenders_then_publishedRevisionIsUsed()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, welcome("welcome"));
        mvc.perform(owner.post("/api/v1/templates/{id}/publish", id));
        mvc.perform(
                owner.patch("/api/v1/templates/{id}", id)
                        .content(Json.write(Map.of("subject", "Unpublished draft"))));

        // WHEN
        RenderedEmail email =
                rendering.render(
                        owner.workspaceId(),
                        "welcome",
                        Map.of(
                                "contact", Map.of("attributes", Map.of("firstName", "Ada")),
                                "workspace", Map.of("name", "Spoofed")));

        // THEN
        assertThat(email.subject()).isEqualTo("Welcome, Ada!");
        assertThat(email.revision()).isEqualTo(1);
        assertThat(email.category()).isEqualTo(TemplateCategory.TRANSACTIONAL);
        assertThat(email.text()).isEqualTo("Hi Ada");
        TemplateSummary summary =
                rendering.find(owner.workspaceId(), UUID.fromString(id)).orElseThrow();
        assertThat(summary.publishedRevision()).isEqualTo(1);
        assertThat(summary.publishedCategory()).isEqualTo(TemplateCategory.TRANSACTIONAL);
        assertThat(
                        rendering
                                .renderRevision(
                                        owner.workspaceId(),
                                        email.revisionId(),
                                        Map.of("contact", Map.of("attributes", Map.of())))
                                .subject())
                .isEqualTo("Welcome, !");
    }

    @Test
    void given_unpublishedOrDeletedTemplate_when_renderingServiceRenders_then_preconditionFailed()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, welcome("welcome"));

        // WHEN
        ApiException unpublished =
                catchThrowableOfType(
                        ApiException.class,
                        () -> rendering.render(owner.workspaceId(), "welcome", Map.of()));
        mvc.perform(owner.delete("/api/v1/templates/{id}", id)).andExpect(status().isNoContent());
        ApiException deleted =
                catchThrowableOfType(
                        ApiException.class,
                        () ->
                                rendering.renderById(
                                        owner.workspaceId(), UUID.fromString(id), Map.of()));

        // THEN
        assertThat(unpublished.code()).isEqualTo(ErrorCode.PRECONDITION_FAILED);
        assertThat(unpublished.getMessage()).contains("not been published");
        assertThat(deleted.code()).isEqualTo(ErrorCode.PRECONDITION_FAILED);
    }

    @Test
    void given_templates_when_listByCategory_then_filtered() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        create(owner, welcome("welcome"));
        Map<String, Object> marketing = welcome("news");
        marketing.put("category", "MARKETING");
        marketing.put("html", "<p>News</p><a href=\"{{unsubscribeUrl}}\">Unsubscribe</a>");
        create(owner, marketing);

        // WHEN
        ResultActions result = mvc.perform(owner.get("/api/v1/templates?category=MARKETING"));

        // THEN
        result.andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].key").value("news"));
        mvc.perform(owner.get("/api/v1/templates"))
                .andExpect(jsonPath("$.items.length()").value(2));
    }

    @Test
    void given_draft_when_patchClearsTextAndPreheader_then_theyAreNull() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> request = welcome("welcome");
        request.put("text", "Plain");
        String id = create(owner, request);

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.patch("/api/v1/templates/{id}", id)
                                .content(Json.write(Map.of("text", "", "preheader", ""))));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value(nullValue()))
                .andExpect(jsonPath("$.preheader").value(nullValue()));
    }

    @Test
    void given_previewWithHugeOutput_when_preview_then_renderLimitError() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> request = welcome("loop");
        request.put(
                "html",
                "{{#each data.a}}{{#each @root.data.a}}{{#each @root.data.a}}x{{/each}}{{/each}}"
                        + "{{/each}}");
        String id = create(owner, request);

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/templates/{id}/preview", id)
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "data",
                                                        Map.of(
                                                                "a",
                                                                Collections.nCopies(1000, 1))))));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(
                        jsonPath("$.error.fields[0].code").value("RENDER_ITERATION_LIMIT_EXCEEDED"))
                .andExpect(
                        jsonPath("$.error.message")
                                .value(startsWith("The template could not be rendered")));
    }

    private void createProvider(Api.Session owner) throws Exception {
        mvc.perform(
                        owner.post("/api/v1/providers")
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "name", "Main",
                                                        "type", "SMTP",
                                                        "fromEmail", "hello@example.com",
                                                        "smtp",
                                                                Map.of(
                                                                        "host", "localhost",
                                                                        "port",
                                                                                SMTP.getSmtp()
                                                                                        .getPort(),
                                                                        "security", "NONE")))))
                .andExpect(status().isCreated());
    }

    private String contactWithFirstName(Api.Session owner, String firstName) throws Exception {
        String body =
                mvc.perform(
                                owner.post("/api/v1/contacts")
                                        .content(
                                                Json.write(
                                                        Map.of(
                                                                "email",
                                                                "grace@example.com",
                                                                "attributes",
                                                                Map.of("firstName", firstName)))))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        return (String) Json.readMap(body).get("id");
    }

    private String create(Api.Session owner, Map<String, Object> request) throws Exception {
        String body =
                mvc.perform(owner.post("/api/v1/templates").content(Json.write(request)))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        return (String) Json.readMap(body).get("id");
    }

    private UUID secondWorkspace(Api.Session owner) throws Exception {
        String body =
                mvc.perform(
                                owner.post("/api/v1/workspaces")
                                        .content(Json.write(Map.of("name", "Other"))))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        return UUID.fromString((String) Json.readMap(body).get("id"));
    }

    private static Map<String, Object> welcome(String key) {
        Map<String, Object> request = new HashMap<>();
        request.put("key", key);
        request.put("name", "Welcome");
        request.put("category", "TRANSACTIONAL");
        request.put("subject", "Welcome, {{default contact.attributes.firstName \"\"}}!");
        request.put("preheader", null);
        request.put("html", "<p>Hi {{default contact.attributes.firstName \"\"}}</p>");

        return request;
    }
}
