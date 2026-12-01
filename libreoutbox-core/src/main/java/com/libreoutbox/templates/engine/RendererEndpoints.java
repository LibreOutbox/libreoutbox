// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.util.DefaultUriBuilderFactory;
import org.springframework.web.util.UriBuilderFactory;

/**
 * The renderer replicas to call. Configured URLs are used as they are, except plain-HTTP URLs with
 * a host name (a Docker or Kubernetes service name), which are expanded to one replica per DNS
 * address and resolved again every {@code refresh}: pooled keep-alive connections would otherwise
 * stick to one replica, and a failed call could not move to another one. Calls rotate through the
 * replicas (client-side round robin), and each replica keeps its own circuit breaker across
 * refreshes.
 */
@Slf4j
public final class RendererEndpoints {
    private static final Pattern IPV4 = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");

    /** One renderer replica with its circuit breaker. */
    public record Endpoint(URI baseUrl, UriBuilderFactory uris, CircuitBreaker breaker) {}

    /** DNS lookup, replaceable in tests. */
    @FunctionalInterface
    public interface Resolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    private final List<URI> configured;
    private final Duration refresh;
    private final Clock clock;
    private final Resolver resolver;
    private final Function<URI, CircuitBreaker> breakers;
    private final Map<URI, Endpoint> known = new ConcurrentHashMap<>();
    private final AtomicInteger next = new AtomicInteger();
    private volatile List<Endpoint> current = List.of();
    private volatile Instant resolvedAt = Instant.EPOCH;

    public RendererEndpoints(
            List<URI> configured,
            Duration refresh,
            Clock clock,
            Resolver resolver,
            Function<URI, CircuitBreaker> breakers) {
        this.configured = List.copyOf(configured);
        this.refresh = refresh;
        this.clock = clock;
        this.resolver = resolver;
        this.breakers = breakers;
    }

    /** Every replica, starting with the next one in round-robin order. */
    public List<Endpoint> rotation() {
        List<Endpoint> endpoints = all();
        int start = Math.floorMod(next.getAndIncrement(), endpoints.size());
        List<Endpoint> rotated = new ArrayList<>(endpoints.size());

        for (int index = 0; index < endpoints.size(); index++) {
            rotated.add(endpoints.get((start + index) % endpoints.size()));
        }

        return rotated;
    }

    /** Every replica as currently known. */
    public List<Endpoint> all() {
        Instant now = clock.instant();

        if (current.isEmpty() || !now.isBefore(resolvedAt.plus(refresh))) {
            refresh(now);
        }

        return current;
    }

    private synchronized void refresh(Instant now) {
        if (!current.isEmpty() && now.isBefore(resolvedAt.plus(refresh))) {
            return;
        }

        Set<URI> bases = new LinkedHashSet<>();
        configured.forEach(url -> bases.addAll(expand(url)));
        known.keySet().retainAll(bases);
        current = bases.stream().map(base -> known.computeIfAbsent(base, this::endpoint)).toList();
        resolvedAt = now;
    }

    private Endpoint endpoint(URI base) {
        return new Endpoint(
                base, new DefaultUriBuilderFactory(base.toString()), breakers.apply(base));
    }

    private List<URI> expand(URI url) {
        String host = url.getHost();

        if (!"http".equalsIgnoreCase(url.getScheme()) || host == null || isLiteral(host)) {
            return List.of(url);
        }

        try {
            List<URI> expanded = new ArrayList<>();

            for (InetAddress address : preferIpv4(resolver.resolve(host))) {
                expanded.add(withHost(url, address.getHostAddress()));
            }

            return expanded.isEmpty() ? List.of(url) : expanded;
        } catch (UnknownHostException exception) {
            log.warn("The renderer host {} could not be resolved", host);

            return List.of(url);
        }
    }

    /**
     * The IPv4 addresses when there are any: the renderer listens on {@code 0.0.0.0} by default, so
     * IPv6 addresses of a dual-stack name would refuse connections.
     */
    private static List<InetAddress> preferIpv4(InetAddress[] addresses) {
        List<InetAddress> ipv4 =
                Arrays.stream(addresses)
                        .filter(address -> address instanceof Inet4Address)
                        .toList();

        return ipv4.isEmpty() ? Arrays.asList(addresses) : ipv4;
    }

    /** IP literals, and localhost (whose IPv6 address local containers usually do not serve). */
    private static boolean isLiteral(String host) {
        return host.startsWith("[")
                || host.contains(":")
                || IPV4.matcher(host).matches()
                || "localhost".equalsIgnoreCase(host);
    }

    private static URI withHost(URI url, String host) {
        try {
            return new URI(url.getScheme(), null, host, url.getPort(), url.getPath(), null, null);
        } catch (URISyntaxException exception) {
            return url;
        }
    }
}
