// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.libreoutbox.messaging.service.FeedbackWorker;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import com.libreoutbox.support.BrevoStub;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Brevo end to end: provider types, provider settings, sending, webhook ingestion and effects. */
class ProviderFeedbackIntegrationTest extends MessagingTestBase {
    private static final WireMockServer BREVO = BrevoStub.server();
    private static final String WEBHOOK_TOKEN = "webhook-token-0123456789";

    @Autowired private FeedbackWorker feedback;

    @BeforeEach
    void stubBrevo() {
        BREVO.resetAll();
        BREVO.stubFor(
                WireMock.post(urlEqualTo("/v3/smtp/email"))
                        .willReturn(
                                aResponse()
                                        .withStatus(201)
                                        .withHeader("Content-Type", "application/json")
                                        .withBody(
                                                "{\"messageId\":\"<brevo-1@smtp-relay.mailin.fr>\"}")));
    }

    @Test
    void given_owner_when_listingProviderTypes_then_installedProvidersWithSettingsAreReturned()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        // THEN
        mvc.perform(owner.get("/api/v1/providers/types"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'BREVO')].feedbackSupported").value(true))
                .andExpect(jsonPath("$[?(@.type == 'BREVO')].settings[0].name").value("apiKey"))
                .andExpect(jsonPath("$[?(@.type == 'BREVO')].settings[0].secret").value(true))
                .andExpect(jsonPath("$[?(@.type == 'SMTP')].deliveryFeedback").value(false))
                .andExpect(jsonPath("$[?(@.type == 'BREVO')].engagementFeedback").value(true))
                .andExpect(jsonPath("$[?(@.type == 'SMTP')].engagementFeedback").value(false))
                .andExpect(jsonPath("$[?(@.type == 'CONSOLE')].developmentOnly").value(true));
    }

    @Test
    void given_sesProvider_when_create_then_credentialsStayPrivateAndTrackingDefaultsToProvider()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String body = sesBody("eu-central-1");

        // WHEN
        Map<String, Object> provider =
                Bodies.read(
                        mvc.perform(owner.post("/api/v1/providers").content(body))
                                .andExpect(status().isCreated()));

        // THEN
        assertThat(provider.get("trackingSource")).isEqualTo("PROVIDER");
        assertThat(provider.toString()).doesNotContain("example-id", "example-secret");
        assertThat(provider.get("configuredSecrets").toString())
                .contains("accessKeyId", "secretAccessKey");
    }

    @Test
    void given_unsignedSesNotification_when_receive_then_unauthorized() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        var provider =
                Bodies.read(
                        mvc.perform(
                                        owner.post("/api/v1/providers")
                                                .content(sesBody("eu-central-1")))
                                .andExpect(status().isCreated()));
        String path =
                URI.create((String) ((Map<?, ?>) provider.get("feedback")).get("url")).getPath();

        // WHEN
        var response =
                mvc.perform(
                        post(path)
                                .contentType(MediaType.TEXT_PLAIN)
                                .content(
                                        Bodies.json(
                                                "Type", "Notification", "SignatureVersion", "2")));

        // THEN
        response.andExpect(status().isUnauthorized());
    }

    @Test
    void given_wrongRegionTopic_when_create_then_topicFieldError() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        var response = mvc.perform(owner.post("/api/v1/providers").content(sesBody("us-east-1")));

        // THEN
        response.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("settings.topicArn"));
    }

    private static String sesBody(String topicRegion) {
        return Bodies.json(
                "type",
                "AWS_SES",
                "name",
                "Amazon SES",
                "fromEmail",
                "hello@example.com",
                "settings",
                Map.of(
                        "accessKeyId",
                        "example-id",
                        "secretAccessKey",
                        "example-secret",
                        "configurationSet",
                        "outbox",
                        "region",
                        "eu-central-1",
                        "topicArn",
                        "arn:aws:sns:" + topicRegion + ":123456789012:outbox"));
    }

    @Test
    void given_brevoProviderWithoutApiKey_when_create_then_settingFieldError() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        // THEN
        mvc.perform(
                        owner.post("/api/v1/providers")
                                .content(
                                        Bodies.json(
                                                "name",
                                                "Brevo",
                                                "type",
                                                "BREVO",
                                                "fromEmail",
                                                "hello@example.com",
                                                "settings",
                                                Map.of("sandbox", true))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("settings.apiKey"))
                .andExpect(jsonPath("$.error.fields[0].code").value("REQUIRED"));
    }

    @Test
    void
            given_sentBrevoMessageTrackedByLibreOutbox_when_providerReportsFeedback_then_itsClickIsIgnored()
                    throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> provider = brevoProvider(owner);
        newsTemplate(owner);
        contact(owner, "ada@example.com", true);
        UUID id = sendOk(owner, "news", "ada@example.com");
        deliverAll();
        String path =
                URI.create((String) ((Map<?, ?>) provider.get("feedback")).get("url")).getPath();
        String body =
                "["
                        + event("delivered", id, "")
                        + ","
                        + event("click", id, ",\"link\":\"https://example.com/offer?id=7\"")
                        + ","
                        + event("spam", id, "")
                        + ","
                        + event("hard_bounce", id, ",\"reason\":\"no such user ada@example.com\"")
                        + "]";

        // WHEN
        mvc.perform(webhook(path, "Bearer " + WEBHOOK_TOKEN, body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(4));
        int applied = feedback.processOnce();

        // THEN
        assertThat(applied).isEqualTo(4);
        assertThat(provider.get("configuredSecrets")).isEqualTo(List.of("apiKey", "webhookToken"));
        assertThat(provider.toString()).doesNotContain("xkeysib", WEBHOOK_TOKEN);
        mvc.perform(owner.get("/api/v1/messages/{id}", id))
                .andExpect(jsonPath("$.status").value("SENT"))
                .andExpect(jsonPath("$.providerMessageId").value("<brevo-1@smtp-relay.mailin.fr>"))
                .andExpect(jsonPath("$.errorCode").value("HARD_BOUNCE"));
        assertThat(eventTypes(owner, id))
                .contains("DELIVERED", "COMPLAINED", "BOUNCED")
                .doesNotContain("CLICKED");
        mvc.perform(owner.get("/api/v1/messages/{id}", id))
                .andExpect(jsonPath("$.clickTracking").value("LIBREOUTBOX"))
                .andExpect(jsonPath("$.firstClickedAt").doesNotExist());
        mvc.perform(owner.get("/api/v1/suppressions"))
                .andExpect(jsonPath("$.items.length()").value(1));
        mvc.perform(owner.get("/api/v1/stats/overview?days=1"))
                .andExpect(jsonPath("$.totals.sent").value(1))
                .andExpect(jsonPath("$.totals.delivered").value(1))
                .andExpect(jsonPath("$.totals.bounced").value(1));
        mvc.perform(webhook(path, "Bearer " + WEBHOOK_TOKEN, body))
                .andExpect(jsonPath("$.accepted").value(0));
    }

    @Test
    void given_brevoAsTrackingSource_when_sentAndReported_then_noPixelAndProviderEventsCountOnce()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> provider = brevoProvider(owner, "PROVIDER");
        newsTemplate(owner);
        contact(owner, "ada@example.com", true);
        UUID id = sendOk(owner, "news", "ada@example.com");
        deliverAll();
        String path =
                URI.create((String) ((Map<?, ?>) provider.get("feedback")).get("url")).getPath();
        String click = event("click", id, ",\"link\":\"https://example.com/offer?id=7\"");
        String body =
                "["
                        + event("opened", id, "")
                        + ","
                        + event("opened", id, ",\"ip\":\"192.0.2.1\"")
                        + ","
                        + click
                        + "]";

        // WHEN
        mvc.perform(webhook(path, "Bearer " + WEBHOOK_TOKEN, body)).andExpect(status().isOk());
        feedback.processOnce();

        // THEN
        String sent = BREVO.getAllServeEvents().get(0).getRequest().getBodyAsString();
        assertThat(sent).doesNotContain("/t/o/", "/t/c/").contains("https://example.com/offer");
        assertThat(provider.get("trackingSource")).isEqualTo("PROVIDER");
        mvc.perform(owner.get("/api/v1/messages/{id}", id))
                .andExpect(jsonPath("$.openTracking").value("PROVIDER"))
                .andExpect(jsonPath("$.clickTracking").value("PROVIDER"))
                .andExpect(jsonPath("$.firstOpenedAt").exists())
                .andExpect(jsonPath("$.events[?(@.type == 'OPENED')].source").value("PROVIDER"))
                .andExpect(jsonPath("$.events[?(@.type == 'CLICKED')].source").value("PROVIDER"));
        assertThat(eventTypes(owner, id).stream().filter("OPENED"::equals).count()).isEqualTo(1);
        mvc.perform(owner.get("/api/v1/stats/overview?days=1"))
                .andExpect(jsonPath("$.totals.opened").value(1))
                .andExpect(jsonPath("$.totals.clicked").value(1));
    }

    @Test
    void given_smtpProvider_when_trackingSourceProvider_then_fieldError() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        // THEN
        mvc.perform(
                        owner.post("/api/v1/providers")
                                .content(
                                        Bodies.json(
                                                "name",
                                                "Main",
                                                "type",
                                                "SMTP",
                                                "fromEmail",
                                                "hello@example.com",
                                                "smtp",
                                                Map.of(
                                                        "host",
                                                        "localhost",
                                                        "port",
                                                        25,
                                                        "security",
                                                        "NONE"),
                                                "trackingSource",
                                                "PROVIDER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("trackingSource"))
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_SUPPORTED"));
    }

    @Test
    void given_invalidWebhookCalls_when_received_then_rejectedWithoutStoring() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> provider = brevoProvider(owner);
        String path =
                URI.create((String) ((Map<?, ?>) provider.get("feedback")).get("url")).getPath();
        String body = event("delivered", UUID.randomUUID(), "");

        // WHEN
        // THEN
        mvc.perform(webhook(path, "Bearer wrong", body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.path").value("/api/v1/provider-feedback/[redacted]"));
        mvc.perform(webhook(path, "Bearer " + WEBHOOK_TOKEN, "not json"))
                .andExpect(status().isBadRequest());
        mvc.perform(webhook("/api/v1/provider-feedback/" + "x".repeat(43), null, body))
                .andExpect(status().isNotFound());
        String rotated =
                (String)
                        Bodies.read(
                                        mvc.perform(
                                                        owner.post(
                                                                "/api/v1/providers/{id}/feedback-url",
                                                                provider.get("id")))
                                                .andExpect(status().isOk()))
                                .get("url");
        mvc.perform(webhook(path, "Bearer " + WEBHOOK_TOKEN, body))
                .andExpect(status().isNotFound());
        mvc.perform(webhook(URI.create(rotated).getPath(), "Bearer " + WEBHOOK_TOKEN, body))
                .andExpect(jsonPath("$.accepted").value(1));
        assertThat(feedback.processOnce()).isEqualTo(1);
        // The event names no known message: it is kept and tried again later.
        assertThat(
                        jdbc.queryForObject(
                                "select attempts from libreoutbox.feedback_inbox", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void given_feedbackUrlTemplate_when_creatingAndRotating_then_urlsUseItAndTheTokenWorks()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        mvc.perform(
                        owner.patch("/api/v1/workspaces/{id}", owner.workspaceId())
                                .content(
                                        Bodies.json(
                                                "links",
                                                Map.of(
                                                        "providerFeedbackUrl",
                                                        "https://api.example1.com/brevo?token={token}"))))
                .andExpect(status().isOk());

        // WHEN
        Map<String, Object> provider = brevoProvider(owner);
        String rotated =
                (String)
                        Bodies.read(
                                        mvc.perform(
                                                        owner.post(
                                                                "/api/v1/providers/{id}/feedback-url",
                                                                provider.get("id")))
                                                .andExpect(status().isOk()))
                                .get("url");

        // THEN
        String created = (String) ((Map<?, ?>) provider.get("feedback")).get("url");
        String prefix = "https://api.example1.com/brevo?token=";
        assertThat(created).startsWith(prefix);
        assertThat(rotated).startsWith(prefix).isNotEqualTo(created);
        String token = rotated.substring(prefix.length());
        mvc.perform(
                        webhook(
                                "/api/v1/provider-feedback/" + token,
                                "Bearer " + WEBHOOK_TOKEN,
                                event("delivered", UUID.randomUUID(), "")))
                .andExpect(jsonPath("$.accepted").value(1));
    }

    private Map<String, Object> brevoProvider(Api.Session owner) throws Exception {
        return brevoProvider(owner, "LIBREOUTBOX");
    }

    private Map<String, Object> brevoProvider(Api.Session owner, String trackingSource)
            throws Exception {
        return Bodies.read(
                mvc.perform(
                                owner.post("/api/v1/providers")
                                        .content(
                                                Bodies.json(
                                                        "name",
                                                        "Brevo",
                                                        "type",
                                                        "BREVO",
                                                        "fromEmail",
                                                        "hello@example.com",
                                                        "trackingSource",
                                                        trackingSource,
                                                        "settings",
                                                        Map.of(
                                                                "apiKey",
                                                                "xkeysib-test",
                                                                "webhookToken",
                                                                WEBHOOK_TOKEN))))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.feedback.supported").value(true))
                        .andExpect(jsonPath("$.settings.apiKey").doesNotExist()));
    }

    private static MockHttpServletRequestBuilder webhook(
            String path, String authorization, String body) {
        var request = post(path).contentType(MediaType.APPLICATION_JSON).content(body);

        return authorization == null ? request : request.header("Authorization", authorization);
    }

    private static String event(String name, UUID reference, String extra) {
        return "{\"event\":\""
                + name
                + "\",\"email\":\"ada@example.com\",\"message-id\":\"<brevo-1@smtp-relay.mailin.fr>\","
                + "\"ts_event\":1764324930,\"X-Mailin-custom\":\"libreoutbox-message-id:"
                + reference
                + "\""
                + extra
                + "}";
    }
}
