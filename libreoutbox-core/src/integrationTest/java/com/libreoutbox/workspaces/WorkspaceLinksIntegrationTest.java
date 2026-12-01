// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.IntegrationTest;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** Email link templates on {@code GET}/{@code PATCH /api/v1/workspaces/{id}}. */
class WorkspaceLinksIntegrationTest extends IntegrationTest {
    private static final String ONE_CLICK =
            "https://api.example1.com/one-click-unsubscribe?token={token}";
    private static final String OPEN = "https://links.example1.com/o/{token}";

    @Test
    void given_newWorkspace_when_get_then_noTemplatesAndTheDefaultLinks() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions result =
                mvc.perform(owner.get("/api/v1/workspaces/{id}", owner.workspaceId()));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.links.oneClickUnsubscribeUrl").doesNotExist())
                .andExpect(jsonPath("$.links.unsubscribeUrl").doesNotExist())
                .andExpect(jsonPath("$.links.openTrackingUrl").doesNotExist())
                .andExpect(jsonPath("$.links.clickTrackingUrl").doesNotExist())
                .andExpect(jsonPath("$.links.providerFeedbackUrl").doesNotExist())
                .andExpect(
                        jsonPath("$.linkDefaults.oneClickUnsubscribeUrl")
                                .value("http://localhost:3000/api/u/{token}"))
                .andExpect(
                        jsonPath("$.linkDefaults.unsubscribeUrl")
                                .value("http://localhost:3000/api/u/{token}"))
                .andExpect(
                        jsonPath("$.linkDefaults.openTrackingUrl")
                                .value("http://localhost:3000/api/t/o/{token}"))
                .andExpect(
                        jsonPath("$.linkDefaults.clickTrackingUrl")
                                .value("http://localhost:3000/api/t/c/{token}/{index}"))
                .andExpect(
                        jsonPath("$.linkDefaults.providerFeedbackUrl")
                                .value("http://localhost:3000/api/v1/provider-feedback/{token}"));
    }

    @Test
    void given_owner_when_patchingASubset_then_onlyThoseChangeAndTheChangeIsAudited()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions result =
                patchLinks(
                        owner,
                        Map.of("oneClickUnsubscribeUrl", ONE_CLICK, "openTrackingUrl", OPEN));
        ResultActions nameOnly =
                mvc.perform(
                        owner.patch("/api/v1/workspaces/{id}", owner.workspaceId())
                                .content(Json.write(Map.of("name", "Renamed"))));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.links.oneClickUnsubscribeUrl").value(ONE_CLICK))
                .andExpect(jsonPath("$.links.openTrackingUrl").value(OPEN))
                .andExpect(jsonPath("$.links.unsubscribeUrl").doesNotExist())
                .andExpect(jsonPath("$.links.clickTrackingUrl").doesNotExist());
        nameOnly.andExpect(status().isOk())
                .andExpect(jsonPath("$.links.oneClickUnsubscribeUrl").value(ONE_CLICK))
                .andExpect(jsonPath("$.links.openTrackingUrl").value(OPEN));
        mvc.perform(owner.get("/api/v1/audit-events"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].action").value("workspace.links_updated"))
                .andExpect(jsonPath("$.items[0].targetType").value("workspace"))
                .andExpect(jsonPath("$.items[0].targetId").value(owner.workspaceId().toString()))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void given_templates_when_patchingNullEmptyOrOmitted_then_resetResetAndUnchanged()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        patchLinks(
                        owner,
                        Map.of(
                                "oneClickUnsubscribeUrl",
                                ONE_CLICK,
                                "openTrackingUrl",
                                OPEN,
                                "providerFeedbackUrl",
                                "https://api.example1.com/feedback/{token}"))
                .andExpect(status().isOk());
        Map<String, Object> reset = new HashMap<>();
        reset.put("oneClickUnsubscribeUrl", null);
        reset.put("openTrackingUrl", "  ");

        // WHEN
        ResultActions result = patchLinks(owner, reset);

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.links.oneClickUnsubscribeUrl").doesNotExist())
                .andExpect(jsonPath("$.links.openTrackingUrl").doesNotExist())
                .andExpect(
                        jsonPath("$.links.providerFeedbackUrl")
                                .value("https://api.example1.com/feedback/{token}"));
    }

    @Test
    void given_invalidTemplates_when_patch_then_fieldErrorsWithStableCodesAndNothingChanges()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> links = new HashMap<>();
        links.put("oneClickUnsubscribeUrl", "https://example.com/u/{token}\r\nBcc: x@example.com");
        links.put("unsubscribeUrl", "https://{token}.example.com/u");
        links.put("openTrackingUrl", "https://example.com/o");
        links.put("clickTrackingUrl", "https://example.com/c/{token}");
        links.put("providerFeedbackUrl", "https://example.com/f/{token}?x=" + "a".repeat(500));

        // WHEN
        ResultActions result = patchLinks(owner, links);

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(
                        jsonPath("$.error.fields[*].field")
                                .value(hasItem("links.providerFeedbackUrl")))
                .andExpect(jsonPath("$.error.fields[*].code").value(hasItem("LENGTH")));
        mvc.perform(owner.get("/api/v1/workspaces/{id}", owner.workspaceId()))
                .andExpect(jsonPath("$.links.oneClickUnsubscribeUrl").doesNotExist());

        links.remove("providerFeedbackUrl");
        patchLinks(owner, links)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields.length()").value(4))
                .andExpect(
                        jsonPath("$.error.fields[0].field").value("links.oneClickUnsubscribeUrl"))
                .andExpect(jsonPath("$.error.fields[0].code").value("INVALID"))
                .andExpect(jsonPath("$.error.fields[1].field").value("links.unsubscribeUrl"))
                .andExpect(jsonPath("$.error.fields[1].code").value("PLACEHOLDER_IN_HOST"))
                .andExpect(jsonPath("$.error.fields[2].field").value("links.openTrackingUrl"))
                .andExpect(jsonPath("$.error.fields[2].code").value("PLACEHOLDER_MISSING"))
                .andExpect(jsonPath("$.error.fields[3].field").value("links.clickTrackingUrl"))
                .andExpect(jsonPath("$.error.fields[3].code").value("PLACEHOLDER_MISSING"));
    }

    @Test
    void given_adminOrEditor_when_patchingLinks_then_forbiddenButReadable() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Api.Session admin = people.join(owner, "admin@example.com", "ADMIN");
        Api.Session editor = people.join(owner, "editor@example.com", "EDITOR");

        // WHEN
        ResultActions byAdmin = patchLinks(admin, Map.of("openTrackingUrl", OPEN));
        ResultActions byEditor = patchLinks(editor, Map.of("openTrackingUrl", OPEN));

        // THEN
        byAdmin.andExpect(status().isForbidden());
        byEditor.andExpect(status().isForbidden());
        mvc.perform(editor.get("/api/v1/workspaces/{id}", owner.workspaceId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.links.openTrackingUrl").doesNotExist())
                .andExpect(jsonPath("$.linkDefaults.openTrackingUrl").exists());
    }

    @Test
    void given_ownerOfAnotherWorkspace_when_patchingLinks_then_forbiddenAndUnchanged()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID second =
                UUID.fromString(
                        (String)
                                Json.readMap(
                                                mvc.perform(
                                                                owner.post("/api/v1/workspaces")
                                                                        .content(
                                                                                Json.write(
                                                                                        Map.of(
                                                                                                "name",
                                                                                                "Second"))))
                                                        .andExpect(status().isCreated())
                                                        .andReturn()
                                                        .getResponse()
                                                        .getContentAsString())
                                        .get("id"));
        Api.Session stranger =
                people.join(owner.inWorkspace(second), "stranger@example.com", "OWNER");

        // WHEN
        ResultActions result =
                mvc.perform(
                        stranger.patch("/api/v1/workspaces/{id}", owner.workspaceId())
                                .content(
                                        Json.write(
                                                Map.of("links", Map.of("openTrackingUrl", OPEN)))));

        // THEN
        result.andExpect(status().isForbidden());
        patchLinks(stranger, Map.of("openTrackingUrl", OPEN)).andExpect(status().isOk());
        mvc.perform(owner.get("/api/v1/workspaces/{id}", owner.workspaceId()))
                .andExpect(jsonPath("$.links.openTrackingUrl").doesNotExist());
    }

    private ResultActions patchLinks(Api.Session session, Map<String, Object> links)
            throws Exception {
        return mvc.perform(
                session.patch("/api/v1/workspaces/{id}", session.workspaceId())
                        .content(Json.write(Map.of("links", links))));
    }
}
