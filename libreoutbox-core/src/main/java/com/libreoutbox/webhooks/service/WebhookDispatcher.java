// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.service;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.json.Json;
import com.libreoutbox.webhooks.config.WebhookProperties;
import com.libreoutbox.webhooks.engine.WebhookSignature;
import com.libreoutbox.webhooks.model.WebhookMethod;
import com.libreoutbox.webhooks.model.WebhookResult;
import com.libreoutbox.webhooks.model.WebhookTarget;
import com.libreoutbox.webhooks.validation.WebhookUrlValidator;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.net.ssl.SSLException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * The controlled HTTP executor of sequence WEBHOOK steps.
 *
 * <ul>
 *   <li>Only configured endpoints (by key) can be called; methods are POST, PUT or PATCH; the body
 *       is the JSON payload, bounded in size.
 *   <li>Redirects are never followed, connect and read timeouts apply, and the response body is
 *       discarded unread once the status has arrived.
 *   <li>The URL is re-validated against the SSRF {@code DestinationPolicy} immediately before every
 *       request, and the JDK client resolves the host through the JVM's DNS cache that the check
 *       just populated.
 *   <li>2xx is success; 408, 429, 5xx, timeouts and connection failures are retryable; redirects,
 *       other 4xx and TLS failures are permanent.
 * </ul>
 */
@Slf4j
@Service
public class WebhookDispatcher implements AutoCloseable {
    public static final String DELIVERY_HEADER = "X-LibreOutbox-Delivery";
    public static final String USER_AGENT = "LibreOutbox";

    private final WebhookEndpointService endpoints;
    private final WebhookUrlValidator urlValidator;
    private final WebhookProperties limits;
    private final Clock clock;
    private final Duration readTimeout;
    private final HttpClient client;

    public WebhookDispatcher(
            WebhookEndpointService endpoints,
            WebhookUrlValidator urlValidator,
            WebhookProperties limits,
            LibreOutboxProperties properties,
            Clock clock) {
        this.endpoints = endpoints;
        this.urlValidator = urlValidator;
        this.limits = limits;
        this.clock = clock;
        this.readTimeout = properties.network().readTimeout();
        this.client =
                HttpClient.newBuilder()
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .connectTimeout(properties.network().connectTimeout())
                        .version(HttpClient.Version.HTTP_1_1)
                        .build();
    }

    /** Delivers the payload with a new delivery id. */
    public WebhookResult deliver(
            UUID workspaceId, String endpointKey, String method, Map<String, Object> payload) {
        return deliver(workspaceId, endpointKey, method, payload, UUID.randomUUID());
    }

    /**
     * Delivers the payload; reuse the same {@code deliveryId} when retrying so receivers can
     * deduplicate.
     */
    public WebhookResult deliver(
            UUID workspaceId,
            String endpointKey,
            String method,
            Map<String, Object> payload,
            UUID deliveryId) {
        Optional<WebhookMethod> httpMethod = WebhookMethod.parse(method);

        if (httpMethod.isEmpty()) {
            return WebhookResult.failure(0, false, "WEBHOOK_METHOD_NOT_ALLOWED");
        }

        Optional<WebhookTarget> target = endpoints.target(workspaceId, endpointKey);

        if (target.isEmpty()) {
            return WebhookResult.failure(0, false, "WEBHOOK_ENDPOINT_NOT_FOUND");
        }

        String body = Json.write(payload == null ? Map.of() : payload);

        if (body.getBytes(StandardCharsets.UTF_8).length > limits.maxPayloadBytes()) {
            return WebhookResult.failure(0, false, "WEBHOOK_PAYLOAD_TOO_LARGE");
        }

        return send(target.get(), httpMethod.get(), body, deliveryId);
    }

    private WebhookResult send(
            WebhookTarget target, WebhookMethod method, String body, UUID deliveryId) {
        URI uri;

        try {
            uri = urlValidator.validate(target.url(), "url");
        } catch (ApiException exception) {
            return destinationFailure(exception);
        }

        try {
            HttpResponse<InputStream> response =
                    client.send(
                            request(uri, target, method, body, deliveryId),
                            HttpResponse.BodyHandlers.ofInputStream());
            discard(response.body());

            return classify(response.statusCode());
        } catch (HttpTimeoutException exception) {
            return WebhookResult.failure(0, true, "WEBHOOK_TIMEOUT");
        } catch (SSLException exception) {
            return WebhookResult.failure(0, false, "WEBHOOK_TLS_FAILED");
        } catch (IOException exception) {
            log.debug("Webhook delivery {} failed", deliveryId, exception);

            return WebhookResult.failure(0, true, "WEBHOOK_CONNECTION_FAILED");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            return WebhookResult.failure(0, true, "WEBHOOK_INTERRUPTED");
        }
    }

    private HttpRequest request(
            URI uri, WebhookTarget target, WebhookMethod method, String body, UUID deliveryId) {
        HttpRequest.Builder builder =
                HttpRequest.newBuilder(uri)
                        .timeout(readTimeout)
                        .header("Content-Type", "application/json")
                        .header("User-Agent", USER_AGENT)
                        .header(DELIVERY_HEADER, deliveryId.toString())
                        .method(
                                method.name(),
                                HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));

        if (target.signingSecret() != null) {
            long now = clock.instant().getEpochSecond();
            builder.header(
                    WebhookSignature.HEADER,
                    WebhookSignature.header(target.signingSecret(), now, body));
        }

        return builder.build();
    }

    /**
     * Closes the response body without reading it: the outcome depends only on the status, and the
     * request timeout covers the response headers alone.
     */
    private static void discard(InputStream body) throws IOException {
        body.close();
    }

    /** Releases the HTTP client's connections when the application stops. */
    @Override
    public void close() {
        client.close();
    }

    static WebhookResult classify(int status) {
        if (status >= 200 && status < 300) {
            return WebhookResult.success(status);
        }

        if (status >= 300 && status < 400) {
            return WebhookResult.failure(status, false, "WEBHOOK_REDIRECT_NOT_FOLLOWED");
        }

        if (status == 408 || status == 429) {
            return WebhookResult.failure(status, true, "WEBHOOK_THROTTLED");
        }

        if (status >= 500) {
            return WebhookResult.failure(status, true, "WEBHOOK_SERVER_ERROR");
        }

        return WebhookResult.failure(status, false, "WEBHOOK_REJECTED");
    }

    private static WebhookResult destinationFailure(ApiException exception) {
        boolean unresolvable =
                exception.fieldErrors().stream()
                        .anyMatch(error -> "UNRESOLVABLE".equals(error.code()));

        return unresolvable
                ? WebhookResult.failure(0, true, "WEBHOOK_CONNECTION_FAILED")
                : WebhookResult.failure(0, false, "WEBHOOK_DESTINATION_FORBIDDEN");
    }
}
