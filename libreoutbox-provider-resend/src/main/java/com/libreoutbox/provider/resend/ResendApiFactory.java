// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend;

import com.libreoutbox.provider.resend.client.ResendApi;
import java.net.http.HttpClient;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

/**
 * Builds the declarative {@link ResendApi} client on the JDK HTTP client (HTTP/2 when offered,
 * pooled keep-alive connections, no redirects) with the configured timeouts.
 */
public final class ResendApiFactory {
    /** Resend rejects requests without a user agent. It names the product, never its version. */
    static final String USER_AGENT = "LibreOutbox";

    private ResendApiFactory() {}

    /**
     * HTTP/2 is negotiated through TLS (ALPN) with the real API; over plain HTTP (test stubs, local
     * proxies) the JDK would attempt an h2c upgrade, which many servers reset, so HTTP/1.1 is used.
     */
    static HttpClient.Version version(ResendProviderProperties properties) {
        return "https".equalsIgnoreCase(properties.baseUrl().getScheme())
                ? HttpClient.Version.HTTP_2
                : HttpClient.Version.HTTP_1_1;
    }

    public static ResendApi create(ResendProviderProperties properties) {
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
                        .defaultHeader(HttpHeaders.USER_AGENT, USER_AGENT)
                        .requestFactory(requests)
                        .build();

        return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(client))
                .build()
                .createClient(ResendApi.class);
    }
}
