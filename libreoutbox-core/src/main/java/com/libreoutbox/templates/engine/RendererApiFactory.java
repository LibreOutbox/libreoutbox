// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import io.micrometer.observation.ObservationRegistry;
import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

/**
 * Builds {@link RendererApi} clients on one shared JDK HTTP client (pooled keep-alive connections,
 * HTTP/1.1 because the renderer is plain HTTP on an internal network and h2c upgrades are often
 * reset, no redirects). Requests are observed (metrics and W3C trace propagation), error answers
 * become {@link RendererException}s, and the optional token is sent as a bearer token.
 */
public final class RendererApiFactory {
    /** Error bodies are small JSON envelopes; never buffer more. */
    private static final int MAX_ERROR_BODY_BYTES = 65_536;

    private RendererApiFactory() {}

    /** The shared HTTP client with the connect timeout. */
    public static HttpClient httpClient(Duration connectTimeout) {
        return HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    /** A client whose responses must arrive within {@code readTimeout}. */
    public static RendererApi create(
            HttpClient http,
            Duration readTimeout,
            String authorization,
            ObservationRegistry observations) {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(readTimeout);
        RestClient.Builder builder =
                RestClient.builder()
                        .requestFactory(requests)
                        .observationRegistry(observations)
                        .defaultStatusHandler(
                                HttpStatusCode::isError,
                                (request, response) -> {
                                    throw toException(response);
                                });

        if (authorization != null) {
            builder.defaultHeader(HttpHeaders.AUTHORIZATION, authorization);
        }

        return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(builder.build()))
                .build()
                .createClient(RendererApi.class);
    }

    private static RendererException toException(ClientHttpResponse response) throws IOException {
        byte[] body;

        try (InputStream stream = response.getBody()) {
            body = stream.readNBytes(MAX_ERROR_BODY_BYTES);
        }

        return RendererErrors.from(
                response.getStatusCode().value(),
                response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER),
                body);
    }
}
