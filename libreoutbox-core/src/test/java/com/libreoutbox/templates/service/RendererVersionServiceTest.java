// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.templates.engine.RendererApi;
import com.libreoutbox.templates.engine.RendererEndpoints;
import com.libreoutbox.templates.model.RendererVersion;
import java.net.InetAddress;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.util.DefaultUriBuilderFactory;
import org.springframework.web.util.UriBuilderFactory;

class RendererVersionServiceTest {
    private static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");

    private final RendererApi api = mock(RendererApi.class);
    private final Clock clock = mock(Clock.class);

    @BeforeEach
    void setClock() {
        when(clock.instant()).thenReturn(NOW);
    }

    @Test
    void given_replicasOfTwoVersions_when_running_then_eachVersionIsListedOnce() {
        // GIVEN
        answer("http://10.0.0.1:8090", "1.1.0");
        answer("http://10.0.0.2:8090", "1.0.4");
        answer("http://10.0.0.3:8090", "1.1.0");

        // WHEN
        List<String> running =
                service("http://10.0.0.1:8090", "http://10.0.0.2:8090", "http://10.0.0.3:8090")
                        .running();

        // THEN
        assertThat(running).containsExactly("1.0.4", "1.1.0");
    }

    @Test
    void given_failingAndMalformedReplicas_when_running_then_theyAreLeftOut() {
        // GIVEN
        answer("http://10.0.0.1:8090", "1.0.4");
        answer("http://10.0.0.2:8090", "<b>1</b>");
        answer("http://10.0.0.3:8090", null);
        when(api.version(uris("http://10.0.0.4:8090")))
                .thenThrow(new IllegalStateException("not found"));

        // WHEN
        List<String> running =
                service(
                                "http://10.0.0.1:8090",
                                "http://10.0.0.2:8090",
                                "http://10.0.0.3:8090",
                                "http://10.0.0.4:8090")
                        .running();

        // THEN
        assertThat(running).containsExactly("1.0.4");
    }

    @Test
    void given_recentAnswer_when_running_then_replicasAreAskedAgainOnlyAfterAMinute() {
        // GIVEN
        answer("http://10.0.0.1:8090", "1.0.4");
        RendererVersionService service = service("http://10.0.0.1:8090");
        service.running();

        // WHEN
        when(clock.instant()).thenReturn(NOW.plusSeconds(59));
        service.running();
        verify(api, times(1)).version(any());
        when(clock.instant()).thenReturn(NOW.plusSeconds(60));
        service.running();

        // THEN
        verify(api, times(2)).version(any());
    }

    private RendererVersionService service(String... urls) {
        RendererEndpoints endpoints =
                new RendererEndpoints(
                        List.of(urls).stream().map(URI::create).toList(),
                        Duration.ofMinutes(5),
                        clock,
                        host -> new InetAddress[0],
                        url -> null);

        return new RendererVersionService(api, endpoints, clock);
    }

    private void answer(String url, String version) {
        when(api.version(uris(url))).thenReturn(new RendererVersion(version));
    }

    private static UriBuilderFactory uris(String url) {
        return argThat(factory ->
                factory != null
                        && ((DefaultUriBuilderFactory) factory)
                                .uriString("")
                                .build()
                                .toString()
                                .equals(url));
    }
}
