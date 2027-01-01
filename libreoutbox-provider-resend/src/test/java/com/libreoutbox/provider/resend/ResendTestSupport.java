// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.FeedbackRequest;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Connections, providers and signed webhook requests for the Resend tests. */
final class ResendTestSupport {
    static final String API_KEY = "re_test_key";
    static final byte[] KEY = "0123456789abcdef01234567".getBytes(StandardCharsets.UTF_8);
    static final String SIGNING_SECRET = "whsec_" + Base64.getEncoder().encodeToString(KEY);
    static final Instant NOW = Instant.parse("2026-12-30T18:00:00Z");
    static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private ResendTestSupport() {}

    static ResendEmailProvider provider(int port, Duration readTimeout, int concurrency) {
        ResendProviderProperties properties =
                new ResendProviderProperties(
                        URI.create("http://localhost:" + port),
                        Duration.ofSeconds(2),
                        readTimeout,
                        concurrency);

        return new ResendEmailProvider(
                ResendApiFactory.create(properties), properties.concurrency(), CLOCK);
    }

    static EmailConnection connection(String apiKey, String signingSecret, String mode) {
        Map<String, String> secrets = new HashMap<>();

        if (apiKey != null) {
            secrets.put(ResendSettings.API_KEY, apiKey);
        }

        if (signingSecret != null) {
            secrets.put(ResendSettings.SIGNING_SECRET, signingSecret);
        }

        return new EmailConnection(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "RESEND",
                "hello@example.org",
                "Example",
                "reply@example.org",
                Map.of(ResendSettings.SENDING_MODE, mode),
                secrets);
    }

    static FeedbackRequest signed(String body) {
        return webhook("msg_1", NOW, signature("msg_1", NOW, body), body);
    }

    static FeedbackRequest webhook(String id, Instant time, String signature, String body) {
        return new FeedbackRequest(
                Map.of(
                        "Svix-Id", List.of(id),
                        "Svix-Timestamp", List.of(String.valueOf(time.getEpochSecond())),
                        "Svix-Signature", List.of(signature)),
                body.getBytes(StandardCharsets.UTF_8));
    }

    static String signature(String id, Instant time, String body) {
        return "v1,"
                + Base64.getEncoder()
                        .encodeToString(
                                ResendSignature.sign(
                                        KEY,
                                        id,
                                        String.valueOf(time.getEpochSecond()),
                                        body.getBytes(StandardCharsets.UTF_8)));
    }

    static String event(String type, String reference, String extra) {
        return "{\"type\":\""
                + type
                + "\",\"created_at\":\"2026-12-30T17:59:58.126Z\",\"data\":{"
                + "\"created_at\":\"2026-12-30T17:00:00.000Z\","
                + "\"email_id\":\"56761188-7520-42d8-8898-ff6fc54ce618\","
                + "\"from\":\"hello@example.org\",\"to\":[\"ada@example.com\"],"
                + "\"subject\":\"Hi\",\"tags\":{\"libreoutbox_message_id\":\""
                + reference
                + "\"}"
                + extra
                + "}}";
    }
}
