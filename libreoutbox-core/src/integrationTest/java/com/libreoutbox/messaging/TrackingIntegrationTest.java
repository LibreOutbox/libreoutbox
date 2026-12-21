// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import jakarta.mail.internet.MimeMessage;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class TrackingIntegrationTest extends MessagingTestBase {
    private static final Pattern CLICK = Pattern.compile("/t/c/([A-Za-z0-9_-]{43})/0");
    private static final Pattern UNSUBSCRIBE = Pattern.compile("/u/([A-Za-z0-9_-]{43})");

    @Test
    void given_trackedLink_when_click_then_redirectsToStoredUrlAndRecordsOneClick()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID id = sentNewsletter(owner);
        String token = clickToken();

        // WHEN
        ResultActions first = mvc.perform(get("/api/t/c/{token}/0", token));
        ResultActions second = mvc.perform(get("/api/t/c/{token}/0", token));

        // THEN
        first.andExpect(status().isFound())
                .andExpect(header().string("Location", "https://example.com/offer?id=7&utm=mail"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
        second.andExpect(status().isFound());
        mvc.perform(owner.get("/api/v1/messages/{id}", id))
                .andExpect(jsonPath("$.firstClickedAt").exists())
                .andExpect(jsonPath("$.events[2].type").value("CLICKED"))
                .andExpect(jsonPath("$.events[2].url").value("https://example.com/offer"))
                .andExpect(jsonPath("$.events.length()").value(3));
        mvc.perform(owner.get("/api/v1/events?name=email.clicked"))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "-1", "99999", "abc", "0x1", "٠"})
    void given_unknownIndex_when_click_then_notFoundPage(String index) throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        sentNewsletter(owner);
        String token = clickToken();

        // WHEN
        ResultActions result = mvc.perform(get("/api/t/c/{token}/{index}", token, index));

        // THEN
        result.andExpect(status().isNotFound())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML));
    }

    @Test
    void given_tamperedToken_when_clickWithRedirectParameter_then_notFoundWithoutRedirect()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        sentNewsletter(owner);
        String token = clickToken();
        String tampered = (token.charAt(0) == 'A' ? 'B' : 'A') + token.substring(1);

        // WHEN
        ResultActions result =
                mvc.perform(get("/api/t/c/{token}/0?url=https://evil.example", tampered));
        ResultActions garbage = mvc.perform(get("/api/t/c/{token}/0", "short"));

        // THEN
        result.andExpect(status().isNotFound()).andExpect(header().doesNotExist("Location"));
        garbage.andExpect(status().isNotFound());
    }

    @Test
    void given_pixel_when_openedByPersonAndProxy_then_oneEventEachAndAlwaysAnImage()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID id = sentNewsletter(owner);
        String token = clickToken();

        // WHEN
        ResultActions person =
                mvc.perform(get("/api/t/o/{token}", token).header("User-Agent", "Thunderbird/128"));
        mvc.perform(get("/api/t/o/{token}", token).header("User-Agent", "Thunderbird/128"));
        mvc.perform(get("/api/t/o/{token}", token).header("User-Agent", "Mozilla/5.0"));
        ResultActions unknown = mvc.perform(get("/api/t/o/{token}", "unknown-token"));

        // THEN
        person.andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_GIF))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
        unknown.andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_GIF));
        mvc.perform(owner.get("/api/v1/messages/{id}", id))
                .andExpect(jsonPath("$.firstOpenedAt").exists())
                .andExpect(jsonPath("$.events.length()").value(4))
                .andExpect(jsonPath("$.events[2].type").value("OPENED"))
                .andExpect(jsonPath("$.events[2].automated").value(false))
                .andExpect(jsonPath("$.events[3].automated").value(true));
        mvc.perform(owner.get("/api/v1/events?name=email.opened"))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void given_unsubscribeLink_when_get_then_confirmationPageWithStrictHeadersAndEscapedName()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        mvc.perform(
                        owner.patch("/api/v1/workspaces/{id}", owner.workspaceId())
                                .content(Bodies.json("name", "<script>alert(1)</script> & Co")))
                .andExpect(status().isOk());
        UUID id = sentNewsletter(owner);
        String token = unsubscribeToken();

        // WHEN
        ResultActions result = mvc.perform(get("/api/u/{token}", token));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("<form method=\"post\">")))
                .andExpect(
                        content()
                                .string(
                                        containsString(
                                                "&lt;script&gt;alert(1)&lt;/script&gt; &amp; Co")))
                .andExpect(content().string(not(containsString("<script>"))))
                .andExpect(
                        header().string(
                                        "Content-Security-Policy",
                                        startsWith("default-src 'none'; style-src 'sha256-")))
                .andExpect(
                        header().string(
                                        "Content-Security-Policy",
                                        containsString("form-action 'self'")))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
        assertThat(eventTypes(owner, id)).doesNotContain("UNSUBSCRIBED");
    }

    @Test
    void given_oneClickPostWithoutCookies_when_unsubscribe_then_contactUnsubscribedOnce()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID id = sentNewsletter(owner);
        String token = unsubscribeToken();

        // WHEN
        ResultActions first =
                mvc.perform(
                        post("/api/u/{token}", token)
                                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                                .content("List-Unsubscribe=One-Click"));
        ResultActions second = mvc.perform(post("/api/u/{token}", token));

        // THEN
        first.andExpect(status().isOk())
                .andExpect(content().string(containsString("You are unsubscribed")))
                .andExpect(
                        header().string(
                                        "Content-Security-Policy",
                                        startsWith("default-src 'none'")));
        second.andExpect(status().isOk());
        mvc.perform(owner.get("/api/v1/contacts?q=ada@example.com"))
                .andExpect(jsonPath("$.items[0].subscribed").value(false))
                .andExpect(jsonPath("$.items[0].status").value("UNSUBSCRIBED"));
        assertThat(eventTypes(owner, id)).containsExactly("QUEUED", "SENT", "UNSUBSCRIBED");
        mvc.perform(owner.get("/api/v1/events?name=email.unsubscribed"))
                .andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(owner.get("/api/v1/events?name=contact.unsubscribed"))
                .andExpect(jsonPath("$.items[0].data.source").value("UNSUBSCRIBE"))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"preview", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", "a.b-c"})
    void given_unknownUnsubscribeToken_when_getOrPost_then_genericNotFoundPage(String token)
            throws Exception {
        // GIVEN
        api.setup("owner@example.com");

        // WHEN
        ResultActions page = mvc.perform(get("/api/u/{token}", token));
        ResultActions unsubscribe = mvc.perform(post("/api/u/{token}", token));

        // THEN
        page.andExpect(status().isNotFound())
                .andExpect(content().string(containsString("not valid")))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
        unsubscribe.andExpect(status().isNotFound());
    }

    @Test
    void given_contactErased_when_unsubscribeAndClick_then_stillAnsweredWithoutPersonalData()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID id = sentNewsletter(owner);
        String unsubscribe = unsubscribeToken();
        String click = clickToken();
        String contactId = (String) message(owner, id).get("contactId");
        mvc.perform(owner.delete("/api/v1/contacts/{id}", contactId))
                .andExpect(status().isNoContent());

        // WHEN
        ResultActions unsubscribed = mvc.perform(post("/api/u/{token}", unsubscribe));
        ResultActions clicked = mvc.perform(get("/api/t/c/{token}/0", click));

        // THEN
        unsubscribed.andExpect(status().isOk());
        clicked.andExpect(status().isNotFound());
        mvc.perform(owner.get("/api/v1/events?name=email.unsubscribed"))
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void given_transactionalDefaults_when_sent_then_pixelIsAddedAndLinksAreKept() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        publishedTemplate(owner, "reset", "TRANSACTIONAL", "Reset", MARKETING_HTML);

        // WHEN
        UUID id = sendOk(owner, "reset", "ada@example.com");
        deliverAll();

        // THEN
        String html = html(lastEmail());
        assertThat(html).contains("/t/o/").contains("https://example.com/offer?id=7&amp;utm=mail");
        assertThat(CLICK.matcher(html).find()).isFalse();
        mvc.perform(owner.get("/api/v1/messages/{id}", id))
                .andExpect(jsonPath("$.openTracking").value("LIBREOUTBOX"))
                .andExpect(jsonPath("$.clickTracking").value("NONE"))
                .andExpect(jsonPath("$.events[0].source").value("LIBREOUTBOX"));
    }

    @Test
    void given_perSendOverride_when_sent_then_overrideWinsOverWorkspaceDefaults() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        publishedTemplate(owner, "receipt", "TRANSACTIONAL", "Receipt", MARKETING_HTML);

        // WHEN
        UUID id =
                Bodies.id(
                        mvc.perform(
                                        owner.post("/api/v1/messages")
                                                .content(
                                                        Bodies.json(
                                                                "template",
                                                                "receipt",
                                                                "to",
                                                                Map.of("email", "ada@example.com"),
                                                                "tracking",
                                                                Map.of(
                                                                        "opens", false, "clicks",
                                                                        true))))
                                .andExpect(status().isAccepted()));
        deliverAll();

        // THEN
        String html = html(lastEmail());
        assertThat(html).doesNotContain("/t/o/");
        assertThat(CLICK.matcher(html).find()).isTrue();
        mvc.perform(owner.get("/api/v1/messages/{id}", id))
                .andExpect(jsonPath("$.openTracking").value("NONE"))
                .andExpect(jsonPath("$.clickTracking").value("LIBREOUTBOX"));
    }

    @Test
    void given_workspaceTurnsMarketingTrackingOff_when_sent_then_nothingIsTrackedAndPixelIgnored()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        mvc.perform(
                        owner.patch("/api/v1/workspaces/{id}", owner.workspaceId())
                                .content(
                                        Bodies.json(
                                                "tracking",
                                                Map.of(
                                                        "marketingOpens",
                                                        false,
                                                        "marketingClicks",
                                                        false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tracking.marketingOpens").value(false))
                .andExpect(jsonPath("$.tracking.marketingClicks").value(false))
                .andExpect(jsonPath("$.tracking.transactionalOpens").value(true))
                .andExpect(jsonPath("$.tracking.transactionalClicks").value(false));

        // WHEN
        UUID id = sentNewsletter(owner);

        // THEN
        String html = html(lastEmail());
        assertThat(html).doesNotContain("/t/o/");
        assertThat(CLICK.matcher(html).find()).isFalse();
        assertThat(eventTypes(owner, id)).doesNotContain("OPENED", "CLICKED");
    }

    private UUID sentNewsletter(Api.Session owner) throws Exception {
        smtpProvider(owner);
        newsTemplate(owner);
        contact(owner, "ada@example.com", true);
        UUID id = sendOk(owner, "news", "ada@example.com");
        deliverAll();

        return id;
    }

    private String clickToken() throws Exception {
        Matcher matcher = CLICK.matcher(html(lastEmail()));
        assertThat(matcher.find()).isTrue();

        return matcher.group(1);
    }

    private String unsubscribeToken() throws Exception {
        Matcher matcher = UNSUBSCRIBE.matcher(lastEmail().getHeader("List-Unsubscribe")[0]);
        assertThat(matcher.find()).isTrue();

        return matcher.group(1);
    }

    private MimeMessage lastEmail() {
        MimeMessage[] received = received();

        return received[received.length - 1];
    }
}
