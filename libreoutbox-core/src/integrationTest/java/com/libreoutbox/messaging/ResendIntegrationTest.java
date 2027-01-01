// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging;

import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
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
import com.libreoutbox.support.ResendStub;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Resend end to end: provider settings, both sending modes and signed webhooks. */
class ResendIntegrationTest extends MessagingTestBase {
    private static final WireMockServer RESEND = ResendStub.server();
    private static final byte[] KEY = "0123456789abcdef01234567".getBytes(StandardCharsets.UTF_8);
    private static final String SIGNING_SECRET = "whsec_" + Base64.getEncoder().encodeToString(KEY);

    @Autowired private FeedbackWorker feedback;

    @BeforeEach
    void stubResend() {
        RESEND.resetAll();
        RESEND.stubFor(
                WireMock.post(urlEqualTo("/emails")).willReturn(okJson("{\"id\":\"resend-1\"}")));
        RESEND.stubFor(
                WireMock.post(urlEqualTo("/emails/batch"))
                        .willReturn(
                                okJson(
                                        "{\"data\":[{\"id\":\"resend-a\"},{\"id\":\"resend-b\"}]}")));
    }

    @Test
    void given_missingApiKey_when_create_then_settingFieldError() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        var response = mvc.perform(owner.post("/api/v1/providers").content(body(Map.of())));

        // THEN
        response.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("settings.apiKey"))
                .andExpect(jsonPath("$.error.fields[0].code").value("REQUIRED"));
    }

    @Test
    void given_defaultMode_when_sendingTwoEmails_then_oneRequestEachWithItsIdempotencyKey()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> provider = resendProvider(owner, Map.of("apiKey", "re_test"));
        welcomeTemplate(owner);
        UUID first = sendOk(owner, "welcome", "ada@example.com");
        sendOk(owner, "welcome", "bob@example.com");

        // WHEN
        deliverAll();

        // THEN
        RESEND.verify(2, postRequestedFor(anyUrl()));
        RESEND.verify(2, postRequestedFor(urlEqualTo("/emails")));
        assertThat(
                        RESEND.getAllServeEvents().stream()
                                .map(event -> event.getRequest().getHeader("Idempotency-Key"))
                                .distinct())
                .hasSize(2)
                .doesNotContainNull();
        assertThat(message(owner, first))
                .containsEntry("status", "SENT")
                .containsEntry("providerMessageId", "resend-1");
        assertThat(provider.toString()).doesNotContain("re_test");
        assertThat(laneRate()).isEqualTo(10);
    }

    @Test
    void given_batchMode_when_sendingTwoEmails_then_oneRequestAndEachGetsItsOwnId()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        resendProvider(owner, Map.of("apiKey", "re_test", "sendingMode", "BATCH"));
        welcomeTemplate(owner);
        UUID first = sendOk(owner, "welcome", "ada@example.com");
        UUID second = sendOk(owner, "welcome", "bob@example.com");

        // WHEN
        deliverAll();

        // THEN
        RESEND.verify(1, postRequestedFor(anyUrl()));
        RESEND.verify(1, postRequestedFor(urlEqualTo("/emails/batch")));
        assertThat(
                        List.of(
                                message(owner, first).get("providerMessageId"),
                                message(owner, second).get("providerMessageId")))
                .containsExactlyInAnyOrder("resend-a", "resend-b");
        assertThat(laneRate()).isEqualTo(500);
    }

    @Test
    void given_signedBounce_when_receivedTwice_then_appliedOnceAndAddressSuppressed()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> provider =
                resendProvider(
                        owner, Map.of("apiKey", "re_test", "webhookSigningSecret", SIGNING_SECRET));
        welcomeTemplate(owner);
        UUID id = sendOk(owner, "welcome", "ada@example.com");
        deliverAll();
        String path = feedbackPath(provider);
        String bounce = bounce(id);

        // WHEN
        mvc.perform(signed(path, bounce))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(1));
        feedback.processOnce();
        mvc.perform(signed(path, bounce)).andExpect(jsonPath("$.accepted").value(0));

        // THEN
        assertThat(eventTypes(owner, id)).contains("BOUNCED");
        mvc.perform(owner.get("/api/v1/suppressions"))
                .andExpect(jsonPath("$.items.length()").value(1));
        assertThat(provider.toString()).doesNotContain(SIGNING_SECRET);
    }

    @Test
    void given_noSigningSecretYet_when_receive_then_rejectedUntilItIsSaved() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> provider = resendProvider(owner, Map.of("apiKey", "re_test"));
        String path = feedbackPath(provider);
        String bounce = bounce(UUID.randomUUID());

        // WHEN
        mvc.perform(signed(path, bounce)).andExpect(status().isUnauthorized());
        mvc.perform(
                        owner.patch("/api/v1/providers/{id}", provider.get("id"))
                                .content(
                                        Bodies.json(
                                                "settings",
                                                Map.of("webhookSigningSecret", SIGNING_SECRET))))
                .andExpect(status().isOk());

        // THEN
        mvc.perform(signed(path, bounce))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(1));
        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(bounce))
                .andExpect(status().isUnauthorized());
    }

    private int laneRate() {
        return jdbc.queryForObject(
                "select rate_per_second from libreoutbox.delivery_lanes", Integer.class);
    }

    private Map<String, Object> resendProvider(Api.Session owner, Map<String, Object> settings)
            throws Exception {
        return Bodies.read(
                mvc.perform(owner.post("/api/v1/providers").content(body(settings)))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.feedback.supported").value(true)));
    }

    private static String body(Map<String, Object> settings) {
        return Bodies.json(
                "name",
                "Resend",
                "type",
                "RESEND",
                "fromEmail",
                "hello@example.com",
                "settings",
                new HashMap<>(settings));
    }

    private static String feedbackPath(Map<String, Object> provider) {
        return URI.create((String) ((Map<?, ?>) provider.get("feedback")).get("url")).getPath();
    }

    private static String bounce(UUID reference) {
        return "{\"type\":\"email.bounced\",\"created_at\":\""
                + Instant.now()
                + "\",\"data\":{\"email_id\":\"resend-1\",\"to\":[\"ada@example.com\"],"
                + "\"tags\":{\"libreoutbox_message_id\":\""
                + reference
                + "\"},\"bounce\":{\"type\":\"Permanent\",\"subType\":\"General\","
                + "\"message\":\"no such user\"}}}";
    }

    private static MockHttpServletRequestBuilder signed(String path, String body) throws Exception {
        String id = "msg_1";
        String timestamp = String.valueOf(Instant.now().getEpochSecond());
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(KEY, "HmacSHA256"));
        byte[] signature =
                mac.doFinal((id + "." + timestamp + "." + body).getBytes(StandardCharsets.UTF_8));

        return post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .header("svix-id", id)
                .header("svix-timestamp", timestamp)
                .header("svix-signature", "v1," + Base64.getEncoder().encodeToString(signature));
    }
}
