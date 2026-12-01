// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.validation;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Redirect URI rules of the MCP authorization specification: every redirect URI uses HTTPS or is a
 * loopback HTTP URI, has no fragment and no user info, and an authorization request must name a
 * registered URI exactly. The only exception is the port of loopback URIs, which native clients
 * (Claude Code, IDEs) choose per session (RFC 8252 section 7.3); it is ignored for {@code
 * 127.0.0.1}, {@code [::1]} and, as Claude Code requires, {@code localhost}.
 */
public final class RedirectUriPolicy {
    public static final int MAX_LENGTH = 1000;
    public static final int MAX_URIS = 20;

    private static final Set<String> LOOPBACK_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]");

    private RedirectUriPolicy() {}

    /** Whether a URI may be registered as a redirect URI. */
    public static boolean isAllowed(String value) {
        if (value == null || value.isBlank() || value.length() > MAX_LENGTH) {
            return false;
        }

        URI uri = parse(value);

        if (uri == null
                || !uri.isAbsolute()
                || uri.getRawFragment() != null
                || uri.getRawUserInfo() != null
                || uri.getHost() == null) {
            return false;
        }

        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);

        return "https".equals(scheme) || ("http".equals(scheme) && isLoopback(uri));
    }

    /** Whether the requested redirect URI matches one of the registered ones. */
    public static boolean matches(List<String> registered, String requested) {
        if (requested == null || !isAllowed(requested)) {
            return false;
        }

        return registered.stream().anyMatch(candidate -> matches(candidate, requested));
    }

    /** Whether every registered redirect URI is a loopback URI (the consent screen warns then). */
    public static boolean isLoopbackOnly(List<String> registered) {
        return !registered.isEmpty()
                && registered.stream()
                        .map(RedirectUriPolicy::parse)
                        .allMatch(RedirectUriPolicy::isLoopbackUri);
    }

    /** The host shown on the consent screen. */
    public static String host(String redirectUri) {
        URI uri = parse(redirectUri);

        return uri == null || uri.getHost() == null ? "" : uri.getHost();
    }

    private static boolean matches(String registered, String requested) {
        if (registered.equals(requested)) {
            return true;
        }

        URI expected = parse(registered);
        URI actual = parse(requested);

        if (!isLoopbackUri(expected) || !isLoopbackUri(actual)) {
            return false;
        }

        return expected.getScheme().equalsIgnoreCase(actual.getScheme())
                && expected.getHost().equalsIgnoreCase(actual.getHost())
                && Objects.equals(expected.getRawPath(), actual.getRawPath())
                && Objects.equals(expected.getRawQuery(), actual.getRawQuery());
    }

    private static boolean isLoopbackUri(URI uri) {
        return uri != null
                && "http".equalsIgnoreCase(uri.getScheme())
                && uri.getHost() != null
                && isLoopback(uri);
    }

    private static boolean isLoopback(URI uri) {
        return LOOPBACK_HOSTS.contains(uri.getHost().toLowerCase(Locale.ROOT));
    }

    private static URI parse(String value) {
        try {
            return new URI(value);
        } catch (URISyntaxException exception) {
            return null;
        }
    }
}
