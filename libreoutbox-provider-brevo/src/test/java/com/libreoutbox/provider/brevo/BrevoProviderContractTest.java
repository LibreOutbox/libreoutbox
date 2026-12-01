// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.brevo;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.EmailProvider;
import com.libreoutbox.provider.api.FeedbackType;
import com.libreoutbox.provider.testkit.EmailProviderContractTest;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.extension.RegisterExtension;

/** The SPI contract against a WireMock stub of the Brevo API. */
class BrevoProviderContractTest extends EmailProviderContractTest {
    @RegisterExtension
    static final WireMockExtension BREVO =
            WireMockExtension.newInstance()
                    .options(wireMockConfig().dynamicPort().templatingEnabled(true))
                    .build();

    private final String reference = UUID.randomUUID().toString();

    @Override
    protected EmailProvider provider() {
        return BrevoTestSupport.provider(BREVO.getPort(), Duration.ofSeconds(5));
    }

    @Override
    protected EmailConnection connection() {
        return BrevoTestSupport.connection(
                BrevoTestSupport.API_KEY, BrevoTestSupport.WEBHOOK_TOKEN, false);
    }

    @Override
    protected void givenBackendAccepts() {
        BREVO.stubFor(
                post(urlEqualTo("/v3/smtp/email"))
                        .willReturn(
                                aResponse()
                                        .withStatus(201)
                                        .withHeader("Content-Type", "application/json")
                                        .withBody(
                                                "{\"messageId\":\"<{{randomValue type='UUID'}}@smtp-relay.mailin.fr>\"}")
                                        .withTransformers("response-template")));
    }

    @Override
    protected Optional<EmailConnection> givenTemporaryFailure() {
        BREVO.stubFor(
                post(urlEqualTo("/v3/smtp/email"))
                        .withHeader("api-key", equalTo("down-key"))
                        .willReturn(aResponse().withStatus(503)));

        return Optional.of(BrevoTestSupport.connection("down-key", null, false));
    }

    @Override
    protected int receivedCount() {
        return BREVO.countRequestsMatching(postRequestedFor(urlEqualTo("/v3/smtp/email")).build())
                .getCount();
    }

    @Override
    protected Optional<FeedbackSamples> feedbackSamples() {
        String batch =
                "["
                        + BrevoTestSupport.event("delivered", reference, "")
                        + ","
                        + BrevoTestSupport.event(
                                "hard_bounce",
                                reference,
                                ",\"reason\":\"unknown user ada@example.com\"")
                        + ","
                        + BrevoTestSupport.event("request", reference, "")
                        + ","
                        + BrevoTestSupport.event("proxy_open", reference, "")
                        + ","
                        + BrevoTestSupport.event(
                                "click", reference, ",\"link\":\"https://example.org/a\"")
                        + "]";

        return Optional.of(
                new FeedbackSamples(
                        connection(),
                        BrevoTestSupport.webhook("Bearer " + BrevoTestSupport.WEBHOOK_TOKEN, batch),
                        List.of(
                                FeedbackType.DELIVERED,
                                FeedbackType.BOUNCED,
                                FeedbackType.OPENED,
                                FeedbackType.CLICKED),
                        BrevoTestSupport.webhook("Bearer wrong-token", batch),
                        BrevoTestSupport.webhook(
                                "Bearer " + BrevoTestSupport.WEBHOOK_TOKEN, "not json")));
    }
}
