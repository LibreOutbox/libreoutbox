// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import jakarta.mail.internet.MimeMessage;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * Workspace email link templates end to end: every link in a sent email comes from the sending
 * workspace's templates, and the tokens they carry work at LibreOutbox's real endpoints (where the
 * workspace's own app forwards the requests).
 */
class EmailLinkTemplatesIntegrationTest extends MessagingTestBase {
    private static final String TOKEN = "([A-Za-z0-9_-]{43})";
    private static final Pattern ONE_CLICK =
            Pattern.compile(
                    "^<https://api\\.example1\\.com/one-click-unsubscribe\\?token=" + TOKEN + ">$");
    private static final Pattern DEFAULT_ONE_CLICK =
            Pattern.compile("^<http://localhost:3000/api/u/" + TOKEN + ">$");
    private static final Pattern CLICK =
            Pattern.compile("href=\"https://links\\.example1\\.com/c/" + TOKEN + "/0\"");
    private static final Pattern PIXEL =
            Pattern.compile("src=\"https://links\\.example1\\.com/o/" + TOKEN + "\\.gif\"");

    @Test
    void given_workspaceWithTemplates_when_sendingMarketingEmail_then_everyLinkUsesTheTemplates()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        useTemplates(owner);

        // WHEN
        UUID id = sentNewsletter(owner);

        // THEN
        MimeMessage email = lastEmail();
        String html = html(email);
        Matcher header = ONE_CLICK.matcher(email.getHeader("List-Unsubscribe")[0]);
        Matcher click = CLICK.matcher(html);
        Matcher pixel = PIXEL.matcher(html);
        assertThat(header.find()).isTrue();
        assertThat(click.find()).isTrue();
        assertThat(pixel.find()).isTrue();
        assertThat(email.getHeader("List-Unsubscribe-Post")[0])
                .isEqualTo("List-Unsubscribe=One-Click");
        String unsubscribeToken = header.group(1);
        assertThat(html)
                .contains(
                        "href=\"https://links.example1.com/unsubscribe/" + unsubscribeToken + "\"")
                .doesNotContain("localhost:3000");
        assertThat(pixel.group(1)).isEqualTo(click.group(1));

        mvc.perform(get("/api/t/c/{token}/0", click.group(1)))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "https://example.com/offer?id=7&utm=mail"));
        mvc.perform(
                        post("/api/u/{token}", unsubscribeToken)
                                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                                .content("List-Unsubscribe=One-Click"))
                .andExpect(status().isOk());
        assertThat(eventTypes(owner, id)).contains("CLICKED", "UNSUBSCRIBED");
    }

    @Test
    void given_secondWorkspaceWithoutTemplates_when_sending_then_itKeepsTheDefaultLinks()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        useTemplates(owner);
        Api.Session second = owner.inWorkspace(newWorkspace(owner));

        // WHEN
        sentNewsletter(second);

        // THEN
        MimeMessage email = lastEmail();
        String html = html(email);
        Matcher header = DEFAULT_ONE_CLICK.matcher(email.getHeader("List-Unsubscribe")[0]);
        assertThat(header.find()).isTrue();
        assertThat(html)
                .contains("href=\"http://localhost:3000/api/u/" + header.group(1) + "\"")
                .contains("http://localhost:3000/api/t/c/")
                .contains("http://localhost:3000/api/t/o/")
                .doesNotContain("example1.com");
    }

    @Test
    void given_onlyOneClickTemplate_when_sending_then_bodyUnsubscribeLinkUsesItToo()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        mvc.perform(
                        owner.patch("/api/v1/workspaces/{id}", owner.workspaceId())
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "links",
                                                        Map.of(
                                                                "oneClickUnsubscribeUrl",
                                                                "https://api.example2.com/u/{token}")))))
                .andExpect(status().isOk());

        // WHEN
        sentNewsletter(owner);

        // THEN
        MimeMessage email = lastEmail();
        Matcher header =
                Pattern.compile("^<https://api\\.example2\\.com/u/" + TOKEN + ">$")
                        .matcher(email.getHeader("List-Unsubscribe")[0]);
        assertThat(header.find()).isTrue();
        assertThat(html(email))
                .contains("href=\"https://api.example2.com/u/" + header.group(1) + "\"")
                .contains("http://localhost:3000/api/t/c/");
    }

    @Test
    void given_messageId_when_usedAsUnsubscribeToken_then_consentIsUnchanged() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID id = sentNewsletter(owner);

        // WHEN
        mvc.perform(post("/api/u/{token}", id)).andExpect(status().isNotFound());

        // THEN
        assertThat(eventTypes(owner, id)).doesNotContain("UNSUBSCRIBED");
        mvc.perform(owner.get("/api/v1/contacts?q=ada@example.com"))
                .andExpect(jsonPath("$.items[0].subscribed").value(true));
    }

    @Test
    void given_externalLinks_when_sending_then_onlyContactsWithAnAttributeReceiveMail()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        mvc.perform(
                        owner.patch("/api/v1/workspaces/{id}", owner.workspaceId())
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "links",
                                                        Map.of(
                                                                "oneClickUnsubscribeUrl",
                                                                        "https://api.example.com/u/{contact.attributes.preferenceKey}?ref={message.id}",
                                                                "unsubscribeUrl",
                                                                        "https://example.com/options/{message.id}?k={contact.attributes.preferenceKey}")))))
                .andExpect(status().isOk());
        smtpProvider(owner);
        newsTemplate(owner);
        contact(owner, "missing@example.com", true);
        UUID contactId = contact(owner, "ada@example.com", true);
        mvc.perform(
                        owner.patch("/api/v1/contacts/{id}", contactId)
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "attributes",
                                                        Map.of("preferenceKey", "recipient-42")))))
                .andExpect(status().isOk());

        // WHEN
        UUID missing = sendOk(owner, "news", "missing@example.com");
        UUID id = sendOk(owner, "news", "ada@example.com");
        deliverAll();

        // THEN
        assertThat(statusOf(owner, missing)).isEqualTo("FAILED");
        assertThat(received()).hasSize(1);
        assertThat(lastEmail().getHeader("List-Unsubscribe"))
                .containsExactly("<https://api.example.com/u/recipient-42?ref=" + id + ">");
        assertThat(html(lastEmail()))
                .contains("href=\"https://example.com/options/" + id + "?k=recipient-42\"");
    }

    private void useTemplates(Api.Session owner) throws Exception {
        mvc.perform(
                        owner.patch("/api/v1/workspaces/{id}", owner.workspaceId())
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "links",
                                                        Map.of(
                                                                "oneClickUnsubscribeUrl",
                                                                "https://api.example1.com/one-click-unsubscribe?token={token}",
                                                                "unsubscribeUrl",
                                                                "https://links.example1.com/unsubscribe/{token}",
                                                                "openTrackingUrl",
                                                                "https://links.example1.com/o/{token}.gif",
                                                                "clickTrackingUrl",
                                                                "https://links.example1.com/c/{token}/{index}")))))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.links.clickTrackingUrl")
                                .value("https://links.example1.com/c/{token}/{index}"));
    }

    private UUID newWorkspace(Api.Session owner) throws Exception {
        String body =
                mvc.perform(
                                owner.post("/api/v1/workspaces")
                                        .content(Json.write(Map.of("name", "Example 2"))))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        return UUID.fromString((String) Json.readMap(body).get("id"));
    }

    private UUID sentNewsletter(Api.Session owner) throws Exception {
        smtpProvider(owner);
        newsTemplate(owner);
        contact(owner, "ada@example.com", true);
        UUID id = sendOk(owner, "news", "ada@example.com");
        deliverAll();

        return id;
    }

    private MimeMessage lastEmail() {
        MimeMessage[] received = received();

        return received[received.length - 1];
    }
}
