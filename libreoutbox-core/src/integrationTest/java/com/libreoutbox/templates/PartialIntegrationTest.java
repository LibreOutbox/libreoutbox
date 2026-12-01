// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.IntegrationTest;
import com.libreoutbox.templates.model.RenderedEmail;
import com.libreoutbox.templates.service.TemplateRenderingService;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class PartialIntegrationTest extends IntegrationTest {
    private static final String FOOTER = "<footer>{{workspace.name}} · v1</footer>";
    private static final String LAYOUT =
            "<html><body><main>{{> @partial-block}}</main>{{> footer}}</body></html>";

    @Autowired private TemplateRenderingService rendering;

    @Test
    void given_layoutAndFooter_when_previewTemplateUsingThem_then_theyAreRenderedFromTheWorkspace()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        createPartial(owner, "footer", FOOTER);
        createPartial(owner, "layout", LAYOUT);
        String id = createTemplate(owner, "welcome", "{{#> layout}}<p>Hello</p>{{/layout}}");

        // WHEN
        ResultActions preview =
                mvc.perform(owner.post("/api/v1/templates/{id}/preview", id).content("{}"));

        // THEN
        preview.andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.html")
                                .value(
                                        containsString(
                                                "<main><p>Hello</p></main><footer>Acme · v1</footer>")));
        mvc.perform(owner.get("/api/v1/templates/{id}", id))
                .andExpect(jsonPath("$.partials", hasItem("layout")))
                .andExpect(jsonPath("$.partials", hasItem("footer")))
                .andExpect(jsonPath("$.variables", hasItem("workspace.name")));
    }

    @Test
    void given_publishedTemplate_when_partialChanges_then_publishedRevisionKeepsItsPinnedPartial()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String footerId = createPartial(owner, "footer", FOOTER);
        String id = createTemplate(owner, "welcome", "<p>Hi</p>{{> footer}}");
        mvc.perform(owner.post("/api/v1/templates/{id}/publish", id)).andExpect(status().isOk());

        // WHEN
        mvc.perform(
                        owner.patch("/api/v1/partials/{id}", footerId)
                                .content(Json.write(Map.of("content", "<footer>v2</footer>"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revision").value(2))
                .andExpect(jsonPath("$.usedBy[0].kind").value("TEMPLATE"))
                .andExpect(jsonPath("$.usedBy[0].key").value("welcome"));
        RenderedEmail published =
                rendering.renderById(owner.workspaceId(), UUID.fromString(id), Map.of());
        ResultActions draft =
                mvc.perform(owner.post("/api/v1/templates/{id}/preview", id).content("{}"));
        ResultActions republished = mvc.perform(owner.post("/api/v1/templates/{id}/publish", id));

        // THEN
        assertThat(published.html()).contains("Acme · v1");
        draft.andExpect(jsonPath("$.html").value(containsString("v2")));
        republished.andExpect(jsonPath("$.publishedRevision").value(2));
        String revisionId =
                (String)
                        Json.readMap(
                                        mvc.perform(owner.get("/api/v1/templates/{id}", id))
                                                .andReturn()
                                                .getResponse()
                                                .getContentAsString())
                                .get("publishedRevisionId");
        mvc.perform(owner.get("/api/v1/templates/{id}/revisions/{revisionId}", id, revisionId))
                .andExpect(jsonPath("$.pinnedPartials[0].key").value("footer"))
                .andExpect(jsonPath("$.pinnedPartials[0].revision").value(2))
                .andExpect(jsonPath("$.partials[0]").value("footer"));
        mvc.perform(owner.get("/api/v1/partials/{id}/revisions", footerId))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].revision").value(2));
        String partialRevisionId =
                (String)
                        Json.readMap(
                                        mvc.perform(owner.get("/api/v1/partials/{id}", footerId))
                                                .andReturn()
                                                .getResponse()
                                                .getContentAsString())
                                .get("revisionId");
        mvc.perform(
                        owner.get(
                                "/api/v1/partials/{id}/revisions/{revisionId}",
                                footerId,
                                partialRevisionId))
                .andExpect(jsonPath("$.key").value("footer"))
                .andExpect(jsonPath("$.revision").value(2));
    }

    @Test
    void
            given_partialInUse_when_delete_then_refusedUntilNothingUsesItAndPinnedRevisionsStillRender()
                    throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String footerId = createPartial(owner, "footer", FOOTER);
        String layoutId = createPartial(owner, "layout", LAYOUT);
        String id = createTemplate(owner, "welcome", "{{#> layout}}x{{/layout}}");
        mvc.perform(owner.post("/api/v1/templates/{id}/publish", id)).andExpect(status().isOk());
        UUID revisionId =
                rendering
                        .renderById(owner.workspaceId(), UUID.fromString(id), Map.of())
                        .revisionId();

        // WHEN
        ResultActions footerInUse = mvc.perform(owner.delete("/api/v1/partials/{id}", footerId));
        ResultActions layoutInUse = mvc.perform(owner.delete("/api/v1/partials/{id}", layoutId));
        mvc.perform(
                        owner.patch("/api/v1/templates/{id}", id)
                                .content(Json.write(Map.of("html", "<p>No layout</p>"))))
                .andExpect(status().isOk());
        ResultActions layoutDeleted = mvc.perform(owner.delete("/api/v1/partials/{id}", layoutId));
        ResultActions footerDeleted = mvc.perform(owner.delete("/api/v1/partials/{id}", footerId));

        // THEN
        footerInUse
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.fields[0].code").value("PARTIAL_IN_USE"))
                .andExpect(
                        jsonPath("$.error.fields[0].message")
                                .value(containsString("partial layout")));
        layoutInUse
                .andExpect(status().isConflict())
                .andExpect(
                        jsonPath("$.error.fields[0].message")
                                .value(containsString("template welcome")));
        layoutDeleted.andExpect(status().isNoContent());
        footerDeleted.andExpect(status().isNoContent());
        assertThat(rendering.renderRevision(owner.workspaceId(), revisionId, Map.of()).html())
                .contains("<main>x</main><footer>Acme · v1</footer>");
    }

    @Test
    void given_invalidOrMissingPartials_when_saving_then_fieldErrorsNameKeyContentAndPartial()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        createPartial(owner, "footer", FOOTER);

        // WHEN
        ResultActions unsafe =
                mvc.perform(
                        owner.post("/api/v1/partials")
                                .content(partial("broken", "<p>\n{{{data.html}}}</p>")));
        ResultActions cycle =
                mvc.perform(owner.post("/api/v1/partials").content(partial("loop", "{{> loop}}")));
        ResultActions missing =
                mvc.perform(
                        owner.post("/api/v1/partials").content(partial("header", "{{> nothing}}")));
        ResultActions duplicate =
                mvc.perform(owner.post("/api/v1/partials").content(partial("footer", "<p>x</p>")));
        ResultActions badKey =
                mvc.perform(
                        owner.post("/api/v1/partials").content(partial("__proto__", "<p>x</p>")));
        ResultActions noName =
                mvc.perform(
                        owner.post("/api/v1/partials")
                                .content(
                                        Json.write(
                                                Map.of("key", "header", "content", "<p>x</p>"))));

        // THEN
        unsafe.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("content"))
                .andExpect(jsonPath("$.error.fields[0].code").value("TEMPLATE_UNESCAPED_OUTPUT"))
                .andExpect(jsonPath("$.error.fields[0].line").value(2));
        cycle.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].code").value("TEMPLATE_PARTIAL_CYCLE"));
        missing.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].code").value("TEMPLATE_PARTIAL_NOT_FOUND"));
        duplicate
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.fields[0].field").value("key"))
                .andExpect(jsonPath("$.error.fields[0].code").value("DUPLICATE"));
        badKey.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("key"));
        noName.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("name"));
    }

    @Test
    void given_partial_when_renamed_then_nameChangesAndKeyRevisionAndUsagesStay() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String footerId = createPartial(owner, "footer", FOOTER);
        createTemplate(owner, "welcome", "<p>Hi</p>{{> footer}}");

        // WHEN
        ResultActions renamed =
                mvc.perform(
                        owner.patch("/api/v1/partials/{id}", footerId)
                                .content(Json.write(Map.of("name", "  Shared footer  "))));

        // THEN
        renamed.andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Shared footer"))
                .andExpect(jsonPath("$.key").value("footer"))
                .andExpect(jsonPath("$.revision").value(1))
                .andExpect(jsonPath("$.usedBy[0].key").value("welcome"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 101})
    void given_invalidName_when_update_then_nameFieldError(int length) throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String footerId = createPartial(owner, "footer", FOOTER);
        String name = length == 1 ? " " : "n".repeat(length);

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.patch("/api/v1/partials/{id}", footerId)
                                .content(Json.write(Map.of("name", name))));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("name"));
    }

    @Test
    void given_partialWithHashArguments_when_saveTemplate_then_itsUseIsStored() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        createPartial(owner, "button", "<a class=\"btn\" href=\"{{url}}\">Go</a>");
        Map<String, Object> request = template("cta", "<p>{{> button url=data.url}}</p>");
        request.put("subject", "{{> button}}");

        // WHEN
        ResultActions result =
                mvc.perform(owner.post("/api/v1/templates").content(Json.write(request)));

        // THEN
        result.andExpect(status().isCreated()).andExpect(jsonPath("$.partials[0]").value("button"));
    }

    @Test
    void given_marketingTemplate_when_unsubscribeLinkComesFromAPartial_then_itIsAccepted()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        createPartial(owner, "legal", "<p><a href=\"{{unsubscribeUrl}}\">Unsubscribe</a></p>");
        Map<String, Object> request = template("news", "<p>News</p>{{> legal}}");
        request.put("category", "MARKETING");

        // WHEN
        ResultActions result =
                mvc.perform(owner.post("/api/v1/templates").content(Json.write(request)));

        // THEN
        result.andExpect(status().isCreated());
    }

    @Test
    void given_partialOfAnotherWorkspace_when_usingOrReadingIt_then_itDoesNotExist()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String footerId = createPartial(owner, "footer", FOOTER);
        Api.Session other = owner.inWorkspace(secondWorkspace(owner));

        // WHEN
        ResultActions template =
                mvc.perform(
                        other.post("/api/v1/templates")
                                .content(Json.write(template("welcome", "{{> footer}}"))));
        ResultActions read = mvc.perform(other.get("/api/v1/partials/{id}", footerId));
        ResultActions update =
                mvc.perform(
                        other.patch("/api/v1/partials/{id}", footerId)
                                .content(Json.write(Map.of("description", "x"))));
        ResultActions delete = mvc.perform(other.delete("/api/v1/partials/{id}", footerId));
        ResultActions list = mvc.perform(other.get("/api/v1/partials"));

        // THEN
        template.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].code").value("TEMPLATE_PARTIAL_NOT_FOUND"));
        read.andExpect(status().isNotFound());
        update.andExpect(status().isNotFound());
        delete.andExpect(status().isNotFound());
        list.andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void given_roles_when_callingPartialEndpoints_then_permissionsAreEnforced() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String footerId = createPartial(owner, "footer", FOOTER);
        Api.Session viewer = people.join(owner, "viewer@example.com", "VIEWER");
        String readKey = api.apiKey(owner, "templates:read");

        // WHEN
        ResultActions viewerList = mvc.perform(viewer.get("/api/v1/partials"));
        ResultActions viewerGet = mvc.perform(viewer.get("/api/v1/partials/{id}", footerId));
        ResultActions viewerCreate =
                mvc.perform(viewer.post("/api/v1/partials").content(partial("x", "<p>x</p>")));
        ResultActions viewerDelete = mvc.perform(viewer.delete("/api/v1/partials/{id}", footerId));
        ResultActions keyCreate =
                mvc.perform(
                        Api.keyPost(readKey, "/api/v1/partials").content(partial("y", "<p>y</p>")));
        ResultActions anonymous = mvc.perform(MockMvcRequestBuilders.get("/api/v1/partials"));

        // THEN
        viewerList
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].key").value("footer"))
                .andExpect(jsonPath("$.items[0].name").value("Partial footer"));
        viewerGet.andExpect(status().isOk());
        viewerCreate.andExpect(status().isForbidden());
        viewerDelete.andExpect(status().isForbidden());
        keyCreate.andExpect(status().isForbidden());
        anonymous.andExpect(status().isUnauthorized());
    }

    private String createPartial(Api.Session owner, String key, String content) throws Exception {
        String body =
                mvc.perform(owner.post("/api/v1/partials").content(partial(key, content)))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        return (String) Json.readMap(body).get("id");
    }

    private String createTemplate(Api.Session owner, String key, String html) throws Exception {
        String body =
                mvc.perform(
                                owner.post("/api/v1/templates")
                                        .content(Json.write(template(key, html))))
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

    private static String partial(String key, String content) {
        return Json.write(Map.of("key", key, "name", "Partial " + key, "content", content));
    }

    private static Map<String, Object> template(String key, String html) {
        Map<String, Object> request = new HashMap<>();
        request.put("key", key);
        request.put("name", key);
        request.put("category", "TRANSACTIONAL");
        request.put("subject", "Hello");
        request.put("html", html);

        return request;
    }
}
