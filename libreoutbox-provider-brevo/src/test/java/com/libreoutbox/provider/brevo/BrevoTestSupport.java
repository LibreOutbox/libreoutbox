// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.brevo;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.FeedbackRequest;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Connections, providers and webhook requests for the Brevo tests. */
final class BrevoTestSupport {
    static final String API_KEY = "xkeysib-test-key";
    static final String WEBHOOK_TOKEN = "webhook-token-123";

    private BrevoTestSupport() {}

    static BrevoEmailProvider provider(int port, Duration readTimeout) {
        BrevoProviderProperties properties =
                new BrevoProviderProperties(
                        URI.create("http://localhost:" + port + "/v3"),
                        Duration.ofSeconds(2),
                        readTimeout,
                        4);

        return new BrevoEmailProvider(BrevoApiFactory.create(properties), properties.concurrency());
    }

    static EmailConnection connection(String apiKey, String webhookToken, boolean sandbox) {
        Map<String, String> secrets = new HashMap<>();

        if (apiKey != null) {
            secrets.put(BrevoEmailProvider.API_KEY, apiKey);
        }

        if (webhookToken != null) {
            secrets.put(BrevoEmailProvider.WEBHOOK_TOKEN, webhookToken);
        }

        return new EmailConnection(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "BREVO",
                "hello@example.org",
                "Example",
                "reply@example.org",
                Map.of(BrevoEmailProvider.SANDBOX, sandbox),
                secrets);
    }

    static FeedbackRequest webhook(String authorization, String body) {
        Map<String, List<String>> headers = new HashMap<>();
        headers.put("Content-Type", List.of("application/json"));

        if (authorization != null) {
            headers.put("Authorization", List.of(authorization));
        }

        return new FeedbackRequest(headers, body.getBytes(StandardCharsets.UTF_8));
    }

    static String event(String name, String reference, String extra) {
        return "{\"event\":\""
                + name
                + "\",\"email\":\"ada@example.com\",\"id\":42,"
                + "\"message-id\":\"<abc@smtp-relay.mailin.fr>\",\"ts_event\":1764324930,"
                + "\"X-Mailin-custom\":\"libreoutbox-message-id:"
                + reference
                + "\""
                + extra
                + "}";
    }
}
