// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.service;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.common.network.DestinationPolicy;
import com.libreoutbox.oauth.config.OAuthProperties;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Fetches client ID metadata documents. A client id URL is untrusted input, so the fetch follows
 * the server-side request forgery rules: HTTPS only, the host must resolve to public addresses only
 * (whatever {@code libreoutbox.network.allow-private-networks} says), an optional host allowlist,
 * no redirects, short timeouts and a small size limit. As in the webhook executor, the JDK client
 * resolves the host through the JVM DNS cache that the check just populated.
 */
@Slf4j
@Component
public class ClientMetadataDocumentFetcher {
    private final OAuthProperties.ClientMetadataDocuments settings;
    private final HttpClient client;

    public ClientMetadataDocumentFetcher(OAuthProperties properties) {
        this.settings = properties.clientMetadataDocuments();
        this.client =
                HttpClient.newBuilder()
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .connectTimeout(settings.fetchTimeout())
                        .build();
    }

    /** Whether a client id has the shape of a metadata document URL (HTTPS with a path). */
    public static boolean isDocumentUrl(String clientId) {
        URI uri = parse(clientId);

        return uri != null
                && clientId.length() <= 1000
                && "https".equals(uri.getScheme())
                && uri.getHost() != null
                && uri.getRawUserInfo() == null
                && uri.getRawFragment() == null
                && uri.getRawPath() != null
                && uri.getRawPath().length() > 1;
    }

    /** The parsed document, or empty when the URL is not allowed or the fetch failed. */
    public Optional<Map<String, Object>> fetch(String url) {
        URI uri = parse(url);

        if (uri == null || !isDocumentUrl(url) || !hostAllowed(uri.getHost())) {
            return Optional.empty();
        }

        try {
            if (!resolvesToPublicAddresses(uri.getHost())) {
                return Optional.empty();
            }

            HttpResponse<InputStream> response =
                    client.send(request(uri), HttpResponse.BodyHandlers.ofInputStream());

            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    return Optional.empty();
                }

                return read(body);
            }
        } catch (IOException exception) {
            log.debug("Client metadata document fetch failed: {}", exception.getClass().getName());

            return Optional.empty();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            return Optional.empty();
        }
    }

    private HttpRequest request(URI uri) {
        return HttpRequest.newBuilder(uri)
                .timeout(settings.fetchTimeout())
                .header("Accept", "application/json")
                .header("User-Agent", "LibreOutbox")
                .GET()
                .build();
    }

    private Optional<Map<String, Object>> read(InputStream body) throws IOException {
        byte[] bytes = body.readNBytes(settings.maxBytes() + 1);

        if (bytes.length > settings.maxBytes()) {
            return Optional.empty();
        }

        try {
            return Optional.of(Json.readMap(new String(bytes, StandardCharsets.UTF_8)));
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    private boolean hostAllowed(String host) {
        List<String> allowed = settings.allowedHosts();

        return allowed.isEmpty()
                || allowed.stream().anyMatch(candidate -> candidate.equalsIgnoreCase(host));
    }

    private static boolean resolvesToPublicAddresses(String host) {
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host.toLowerCase(Locale.ROOT));

            for (InetAddress address : addresses) {
                if (!DestinationPolicy.isPublic(address)
                        || address.isAnyLocalAddress()
                        || address.isMulticastAddress()) {
                    return false;
                }
            }

            return addresses.length > 0;
        } catch (UnknownHostException exception) {
            return false;
        }
    }

    private static URI parse(String value) {
        if (value == null) {
            return null;
        }

        try {
            return new URI(value);
        } catch (URISyntaxException exception) {
            return null;
        }
    }
}
