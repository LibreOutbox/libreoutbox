// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class MessagePreviewIntegrationTest extends MessagingTestBase {
    private static final String TOKEN_LINK_HTML =
            "<p>Hi {{default contact.attributes.firstName \"\"}}</p>"
                    + "<p><a href=\"https://example.com/offer?id=7\">Offer</a>"
                    + " <a href=\"https://example.com/reset?token=abc\">Reset</a>"
                    + " <a href=\"https://example.com/offer?id=7\">Again</a>"
                    + " <a href=\"{{unsubscribeUrl}}\">Unsubscribe</a></p>";

    @Test
    void given_sentMarketingMessage_when_preview_then_renderedWithoutTracking() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        publishedTemplate(owner, "news", "MARKETING", "News for you", TOKEN_LINK_HTML);
        contact(owner, "ada@example.com", true);
        UUID id = sendOk(owner, "news", "ada@example.com");
        deliverAll();
        assertThat(html(received()[0])).contains("/api/t/o/");
        List<String> eventsBefore = eventTypes(owner, id);

        // WHEN
        ResultActions result = mvc.perform(owner.get("/api/v1/messages/{id}/preview", id));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Security-Policy", containsString("sandbox")))
                .andExpect(header().string("Content-Disposition", containsString("attachment")))
                .andExpect(jsonPath("$.messageId").value(id.toString()))
                .andExpect(jsonPath("$.templateKey").value("news"))
                .andExpect(jsonPath("$.subject").value("News for you"))
                .andExpect(jsonPath("$.html").value(containsString("Hi Ada")))
                .andExpect(
                        jsonPath("$.html").value(containsString("https://example.com/offer?id=7")))
                .andExpect(jsonPath("$.html").value(not(containsString("/api/t/"))))
                .andExpect(jsonPath("$.html").value(not(containsString("/api/u/"))))
                .andExpect(jsonPath("$.html").value(containsString("#unsubscribe-preview")))
                .andExpect(jsonPath("$.text").value(containsString("Hi Ada")))
                .andExpect(jsonPath("$.links.length()").value(2))
                .andExpect(jsonPath("$.links[0].url").value("https://example.com/offer?id=7"))
                .andExpect(jsonPath("$.links[0].possiblyOneTime").value(false))
                .andExpect(jsonPath("$.links[1].url").value("https://example.com/reset?token=abc"))
                .andExpect(jsonPath("$.links[1].possiblyOneTime").value(true));
        assertThat(eventTypes(owner, id)).isEqualTo(eventsBefore);
    }

    @Test
    @SuppressWarnings("unchecked")
    void given_sentMessage_when_previewedThroughMcp_then_oneTimeLinksAreRemoved() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        publishedTemplate(owner, "news", "MARKETING", "News for you", TOKEN_LINK_HTML);
        contact(owner, "ada@example.com", true);
        UUID id = sendOk(owner, "news", "ada@example.com");
        deliverAll();
        publishedTemplate(owner, "receipt", "TRANSACTIONAL", "Receipt", "<p>Thanks</p>");
        String token =
                (String) oauth.connect(owner, "messages:read", "messages:send").get("access_token");
        Map<String, Object> sent =
                oauth.callTool(
                        token,
                        "send_transactional_email",
                        owner.workspaceId(),
                        Map.of(
                                "template",
                                "receipt",
                                "to",
                                Map.of("email", "bob@example.com"),
                                "idempotencyKey",
                                "mcp-untracked-1",
                                "tracking",
                                Map.of("opens", false, "clicks", false)));
        String sentId = (String) ((Map<String, Object>) sent.get("structuredContent")).get("id");

        // WHEN
        Map<String, Object> result =
                oauth.callTool(
                        token,
                        "preview_email",
                        owner.workspaceId(),
                        Map.of("messageId", id.toString()));
        Map<String, Object> listed =
                oauth.callTool(
                        token,
                        "list_emails",
                        owner.workspaceId(),
                        Map.of("search", "ada@example.com", "size", 1));

        // THEN
        assertThat(result.get("isError")).isEqualTo(false);
        Map<String, Object> preview = (Map<String, Object>) result.get("structuredContent");
        assertThat(preview.get("subject")).isEqualTo("News for you");
        assertThat((String) preview.get("text")).contains("Hi Ada");
        assertThat(preview.toString())
                .doesNotContain("token=abc")
                .doesNotContain("html")
                .contains("https://example.com/offer?id=7");
        assertThat(listed.toString()).contains(id.toString());
        assertThat(sent.get("isError")).as(sent.toString()).isEqualTo(false);
        assertThat(
                        oauth.callTool(
                                        token,
                                        "get_email_status",
                                        owner.workspaceId(),
                                        Map.of("messageId", sentId))
                                .toString())
                .contains("openTracking=NONE")
                .contains("clickTracking=NONE");
    }

    @Test
    void given_purgedRenderData_when_preview_then_contentExpired() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        UUID id = sendOk(owner, "welcome", "ada@example.com");
        deliverAll();
        jdbc.update("update libreoutbox.messages set render_data = null where id = ?", id);

        // WHEN
        ResultActions result = mvc.perform(owner.get("/api/v1/messages/{id}/preview", id));

        // THEN
        result.andExpect(status().isGone())
                .andExpect(jsonPath("$.error.code").value("MESSAGE_CONTENT_EXPIRED"));
    }

    @Test
    void given_erasedContactOrDeletedTemplate_when_preview_then_contentExpired() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        String templateId = welcomeTemplate(owner);
        UUID erasedContact = contact(owner, "ada@example.com", true);
        UUID ofErased = sendOk(owner, "welcome", "ada@example.com");
        UUID ofDeletedTemplate = sendOk(owner, "welcome", "bob@example.com");
        deliverAll();
        mvc.perform(owner.delete("/api/v1/contacts/{id}", erasedContact))
                .andExpect(status().isNoContent());
        mvc.perform(owner.delete("/api/v1/templates/{id}", templateId))
                .andExpect(status().isNoContent());

        // WHEN
        ResultActions erased = mvc.perform(owner.get("/api/v1/messages/{id}/preview", ofErased));
        ResultActions deleted =
                mvc.perform(owner.get("/api/v1/messages/{id}/preview", ofDeletedTemplate));

        // THEN
        erased.andExpect(status().isGone())
                .andExpect(jsonPath("$.error.code").value("MESSAGE_CONTENT_EXPIRED"));
        deleted.andExpect(status().isGone())
                .andExpect(jsonPath("$.error.code").value("MESSAGE_CONTENT_EXPIRED"));
    }

    @Test
    void given_otherWorkspaceMissingPermissionOrAnonymous_when_preview_then_rejected()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        UUID id = sendOk(owner, "welcome", "ada@example.com");
        deliverAll();
        Api.Session other = owner.inWorkspace(secondWorkspace(owner));
        String sender = api.apiKey(owner, "messages:send");
        String reader = api.apiKey(owner, "messages:read");
        Api.Session viewer = people.join(owner, "viewer@example.com", "VIEWER");

        // WHEN
        ResultActions crossWorkspace = mvc.perform(other.get("/api/v1/messages/{id}/preview", id));
        ResultActions forbidden =
                mvc.perform(Api.keyGet(sender, "/api/v1/messages/" + id + "/preview"));
        ResultActions allowed =
                mvc.perform(Api.keyGet(reader, "/api/v1/messages/" + id + "/preview"));
        ResultActions viewerRead = mvc.perform(viewer.get("/api/v1/messages/{id}/preview", id));
        ResultActions anonymous = mvc.perform(get("/api/v1/messages/{id}/preview", id));

        // THEN
        crossWorkspace.andExpect(status().isNotFound());
        forbidden.andExpect(status().isForbidden());
        allowed.andExpect(status().isOk());
        viewerRead.andExpect(status().isOk());
        anonymous.andExpect(status().isUnauthorized());
    }

    @Test
    void given_messages_when_searchAndFilter_then_exactIndexedMatchesNewestFirst()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        newsTemplate(owner);
        UUID first = sendOk(owner, "welcome", "ada@example.com");
        UUID second = sendOk(owner, "news", "ada@example.com");
        UUID third = sendOk(owner, "welcome", "bob@example.com");

        // WHEN
        ResultActions byRecipient = mvc.perform(owner.get("/api/v1/messages?q=ADA@example.com"));
        ResultActions byId = mvc.perform(owner.get("/api/v1/messages?q={id}", second));
        ResultActions byTemplate = mvc.perform(owner.get("/api/v1/messages?templateKey=welcome"));
        ResultActions byOrigin = mvc.perform(owner.get("/api/v1/messages?origin=CAMPAIGN"));
        ResultActions future = mvc.perform(owner.get("/api/v1/messages?from=2999-01-01T00:00:00Z"));
        ResultActions partial = mvc.perform(owner.get("/api/v1/messages?q=ada@"));
        ResultActions badCursor = mvc.perform(owner.get("/api/v1/messages?cursor=@@"));

        // THEN
        byRecipient
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(second.toString()))
                .andExpect(jsonPath("$.items[1].id").value(first.toString()));
        byId.andExpect(jsonPath("$.items.length()").value(1));
        byTemplate
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(third.toString()));
        byOrigin.andExpect(jsonPath("$.items.length()").value(0));
        future.andExpect(jsonPath("$.items.length()").value(0));
        partial.andExpect(jsonPath("$.items.length()").value(0));
        badCursor
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("cursor"));
    }

    @Test
    void given_moreMessagesThanPageSize_when_followCursor_then_everyMessageOnce() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        UUID first = sendOk(owner, "welcome", "a@example.com");
        UUID second = sendOk(owner, "welcome", "b@example.com");
        UUID third = sendOk(owner, "welcome", "c@example.com");

        // WHEN
        ResultActions page1 = mvc.perform(owner.get("/api/v1/messages?size=2"));
        String cursor = (String) ((Map<?, ?>) Bodies.read(page1).get("page")).get("nextCursor");
        ResultActions page2 =
                mvc.perform(owner.get("/api/v1/messages?size=2&cursor={cursor}", cursor));

        // THEN
        page1.andExpect(jsonPath("$.items[0].id").value(third.toString()))
                .andExpect(jsonPath("$.items[1].id").value(second.toString()))
                .andExpect(jsonPath("$.page.hasNext").value(true))
                .andExpect(jsonPath("$.page.number").doesNotExist())
                .andExpect(jsonPath("$.page.totalElements").doesNotExist());
        page2.andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first.toString()))
                .andExpect(jsonPath("$.page.hasNext").value(false));
    }
}
