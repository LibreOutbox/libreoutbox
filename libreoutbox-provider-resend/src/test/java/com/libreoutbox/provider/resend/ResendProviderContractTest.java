// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend;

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

/** The SPI contract against a WireMock stub of the Resend API. */
class ResendProviderContractTest extends EmailProviderContractTest {
    @RegisterExtension
    static final WireMockExtension RESEND =
            WireMockExtension.newInstance()
                    .options(wireMockConfig().dynamicPort().templatingEnabled(true))
                    .build();

    private final String reference = UUID.randomUUID().toString();

    @Override
    protected EmailProvider provider() {
        return ResendTestSupport.provider(RESEND.getPort(), Duration.ofSeconds(5), 4);
    }

    @Override
    protected EmailConnection connection() {
        return ResendTestSupport.connection(
                ResendTestSupport.API_KEY, ResendTestSupport.SIGNING_SECRET, ResendSettings.SINGLE);
    }

    @Override
    protected void givenBackendAccepts() {
        RESEND.stubFor(
                post(urlEqualTo("/emails"))
                        .willReturn(
                                aResponse()
                                        .withStatus(200)
                                        .withHeader("Content-Type", "application/json")
                                        .withBody("{\"id\":\"{{randomValue type='UUID'}}\"}")
                                        .withTransformers("response-template")));
    }

    @Override
    protected Optional<EmailConnection> givenTemporaryFailure() {
        RESEND.stubFor(
                post(urlEqualTo("/emails"))
                        .withHeader("Authorization", equalTo("Bearer down-key"))
                        .willReturn(aResponse().withStatus(503)));

        return Optional.of(ResendTestSupport.connection("down-key", null, ResendSettings.SINGLE));
    }

    @Override
    protected int receivedCount() {
        return RESEND.countRequestsMatching(postRequestedFor(urlEqualTo("/emails")).build())
                .getCount();
    }

    @Override
    protected Optional<FeedbackSamples> feedbackSamples() {
        String delivered = ResendTestSupport.event("email.delivered", reference, "");

        return Optional.of(
                new FeedbackSamples(
                        connection(),
                        ResendTestSupport.signed(delivered),
                        List.of(FeedbackType.DELIVERED),
                        ResendTestSupport.webhook(
                                "msg_1", ResendTestSupport.NOW, "v1,AAAA", delivered),
                        ResendTestSupport.signed("not json")));
    }
}
