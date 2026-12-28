// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.system.config;

import com.libreoutbox.system.engine.ReleaseFeedApi;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

/** The client of the published release list. */
@Configuration(proxyBeanMethods = false)
public class VersionConfiguration {
    /** Someone is waiting for the page, so an unreachable host must fail quickly. */
    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    @Bean
    ReleaseFeedApi releaseFeedApi(VersionProperties properties) {
        return createApi(properties.updateUrl());
    }

    /** A client without redirects whose user agent names no version. */
    public static ReleaseFeedApi createApi(String url) {
        HttpClient http =
                HttpClient.newBuilder()
                        .connectTimeout(TIMEOUT)
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(TIMEOUT);
        RestClient client =
                RestClient.builder()
                        .requestFactory(requests)
                        .baseUrl(url)
                        .defaultHeader(HttpHeaders.USER_AGENT, "LibreOutbox")
                        .build();

        return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(client))
                .build()
                .createClient(ReleaseFeedApi.class);
    }
}
