// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.validation;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.network.DestinationPolicy;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Validates webhook URLs: absolute {@code https} URLs (plain {@code http} only when private
 * networks are allowed, for local development), at most 2048 characters, without credentials, and
 * with a host that passes the SSRF {@link DestinationPolicy}.
 */
@Component
public class WebhookUrlValidator {
    public static final int MAX_LENGTH = 2048;

    private final DestinationPolicy destinations;
    private final boolean allowHttp;

    public WebhookUrlValidator(DestinationPolicy destinations, LibreOutboxProperties properties) {
        this.destinations = destinations;
        this.allowHttp = properties.network().allowPrivateNetworks();
    }

    /** Returns the parsed URL or throws a field error on {@code field}. */
    public URI validate(String url, String field) {
        URI uri = parse(url, field);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);

        if (!"https".equals(scheme) && !("http".equals(scheme) && allowHttp)) {
            throw ApiException.invalidField(
                    field, "INSECURE_URL", allowHttp ? "must use http or https" : "must use https");
        }

        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw ApiException.invalidField(field, "INVALID", "must contain a host");
        }

        if (uri.getRawUserInfo() != null) {
            throw ApiException.invalidField(
                    field, "INVALID", "must not contain credentials; use a signing secret");
        }

        destinations.resolve(hostOf(uri), field);

        return uri;
    }

    private static URI parse(String url, String field) {
        if (url == null || url.isBlank() || url.length() > MAX_LENGTH) {
            throw ApiException.invalidField(
                    field, "INVALID", "must be an absolute URL of at most 2048 characters");
        }

        try {
            URI uri = new URI(url.trim());

            if (!uri.isAbsolute() || uri.isOpaque()) {
                throw ApiException.invalidField(field, "INVALID", "must be an absolute URL");
            }

            return uri;
        } catch (URISyntaxException exception) {
            throw ApiException.invalidField(field, "INVALID", "must be a valid URL");
        }
    }

    /** The host without the brackets of IPv6 literals. */
    private static String hostOf(URI uri) {
        String host = uri.getHost();

        return host.startsWith("[") && host.endsWith("]")
                ? host.substring(1, host.length() - 1)
                : host;
    }
}
