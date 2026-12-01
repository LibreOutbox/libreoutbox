// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.templates.engine.RendererEndpoints.Endpoint;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class RendererEndpointsTest {
    private final MutableClock clock = new MutableClock();

    @Test
    void given_serviceName_when_all_then_everyDnsAddressIsAReplica() {
        // GIVEN
        RendererEndpoints endpoints =
                endpoints(
                        List.of(URI.create("http://renderer:8090")),
                        host -> addresses("10.0.0.1", "10.0.0.2"));

        // WHEN
        List<Endpoint> all = endpoints.all();

        // THEN
        assertThat(all)
                .extracting(Endpoint::baseUrl)
                .containsExactly(
                        URI.create("http://10.0.0.1:8090"), URI.create("http://10.0.0.2:8090"));
    }

    @Test
    void given_dualStackName_when_all_then_onlyIpv4AddressesAreUsed() {
        // GIVEN
        RendererEndpoints endpoints =
                endpoints(
                        List.of(URI.create("http://renderer:8090")),
                        host -> addresses("fd00::1", "10.0.0.1"));

        // WHEN
        List<Endpoint> all = endpoints.all();

        // THEN
        assertThat(all)
                .extracting(Endpoint::baseUrl)
                .containsExactly(URI.create("http://10.0.0.1:8090"));
    }

    @Test
    void given_ipv6OnlyName_when_all_then_ipv6AddressesAreUsed() {
        // GIVEN
        RendererEndpoints endpoints =
                endpoints(
                        List.of(URI.create("http://renderer:8090")), host -> addresses("fd00::1"));

        // WHEN
        List<Endpoint> all = endpoints.all();

        // THEN
        assertThat(all)
                .extracting(endpoint -> endpoint.baseUrl().getHost())
                .containsExactly("[fd00:0:0:0:0:0:0:1]");
    }

    @Test
    void given_literalsHttpsAndLocalhost_when_all_then_urlsAreUsedAsTheyAre() {
        // GIVEN
        List<URI> urls =
                List.of(
                        URI.create("http://10.0.0.9:8080"),
                        URI.create("https://renderer.example.com"),
                        URI.create("http://localhost:8090"));
        RendererEndpoints endpoints =
                endpoints(
                        urls,
                        host -> {
                            throw new AssertionError("must not resolve " + host);
                        });

        // WHEN
        List<Endpoint> all = endpoints.all();

        // THEN
        assertThat(all).extracting(Endpoint::baseUrl).containsExactlyElementsOf(urls);
    }

    @Test
    void given_unresolvableName_when_all_then_theUrlIsKeptSoTheCallFailsVisibly() {
        // GIVEN
        RendererEndpoints endpoints =
                endpoints(
                        List.of(URI.create("http://renderer:8090")),
                        host -> {
                            throw new UnknownHostException(host);
                        });

        // WHEN
        List<Endpoint> all = endpoints.all();

        // THEN
        assertThat(all)
                .extracting(Endpoint::baseUrl)
                .containsExactly(URI.create("http://renderer:8090"));
    }

    @Test
    void given_severalReplicas_when_rotation_then_eachCallStartsWithTheNextReplica() {
        // GIVEN
        RendererEndpoints endpoints =
                endpoints(
                        List.of(URI.create("http://a:1"), URI.create("http://b:1")),
                        host -> addresses(host.equals("a") ? "10.0.0.1" : "10.0.0.2"));

        // WHEN
        URI first = endpoints.rotation().get(0).baseUrl();
        URI second = endpoints.rotation().get(0).baseUrl();

        // THEN
        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void given_refreshInterval_when_addressesChange_then_newReplicasAppearAndBreakersSurvive() {
        // GIVEN
        AtomicReference<String[]> dns = new AtomicReference<>(new String[] {"10.0.0.1"});
        AtomicInteger lookups = new AtomicInteger();
        RendererEndpoints endpoints =
                endpoints(
                        List.of(URI.create("http://renderer:8090")),
                        host -> {
                            lookups.incrementAndGet();

                            return addresses(dns.get());
                        });
        CircuitBreaker breaker = endpoints.all().get(0).breaker();

        // WHEN
        dns.set(new String[] {"10.0.0.1", "10.0.0.3"});
        List<Endpoint> beforeRefresh = endpoints.all();
        clock.advance(Duration.ofSeconds(31));
        List<Endpoint> afterRefresh = endpoints.all();

        // THEN
        assertThat(beforeRefresh).hasSize(1);
        assertThat(afterRefresh).hasSize(2);
        assertThat(afterRefresh.get(0).breaker()).isSameAs(breaker);
        assertThat(lookups).hasValue(2);
    }

    private RendererEndpoints endpoints(List<URI> urls, RendererEndpoints.Resolver resolver) {
        return new RendererEndpoints(
                urls,
                Duration.ofSeconds(30),
                clock,
                resolver,
                url -> new CircuitBreaker(3, Duration.ofSeconds(30), clock));
    }

    private static InetAddress[] addresses(String... ips) throws UnknownHostException {
        InetAddress[] addresses = new InetAddress[ips.length];

        for (int index = 0; index < ips.length; index++) {
            addresses[index] = InetAddress.getByName(ips[index]);
        }

        return addresses;
    }
}
