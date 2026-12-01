// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.brevo;

import com.libreoutbox.provider.brevo.client.BrevoApi;
import java.net.http.HttpClient;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

/**
 * Builds the declarative {@link BrevoApi} client on the JDK HTTP client (HTTP/2 when offered,
 * pooled keep-alive connections, no redirects) with the configured timeouts.
 */
public final class BrevoApiFactory {
    private BrevoApiFactory() {}

    /**
     * HTTP/2 is negotiated through TLS (ALPN) with the real API; over plain HTTP (test stubs, local
     * proxies) the JDK would attempt an h2c upgrade, which many servers reset, so HTTP/1.1 is used.
     */
    static HttpClient.Version version(BrevoProviderProperties properties) {
        return "https".equalsIgnoreCase(properties.baseUrl().getScheme())
                ? HttpClient.Version.HTTP_2
                : HttpClient.Version.HTTP_1_1;
    }

    public static BrevoApi create(BrevoProviderProperties properties) {
        HttpClient http =
                HttpClient.newBuilder()
                        .connectTimeout(properties.connectTimeout())
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .version(version(properties))
                        .build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(properties.readTimeout());
        RestClient client =
                RestClient.builder()
                        .baseUrl(properties.baseUrl().toString())
                        .requestFactory(requests)
                        .build();

        return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(client))
                .build()
                .createClient(BrevoApi.class);
    }
}
