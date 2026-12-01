// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.validation;

import com.libreoutbox.oauth.model.ClientMetadata;
import com.libreoutbox.oauth.model.OAuthError;
import com.libreoutbox.oauth.model.OAuthException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Validates client ID metadata documents. Clients must use the public authorization-code profile:
 * {@code token_endpoint_auth_method} {@code none} (or absent), grant types including {@code
 * authorization_code} (only it and {@code refresh_token} are ever issued; other listed grant types
 * are ignored), response types including {@code code}. A metadata document that prefers {@code
 * private_key_jwt} (ChatGPT offers both) is accepted and treated as a public client, because PKCE
 * protects the code either way.
 *
 * <p>{@code client_uri} and {@code logo_uri} must be absolute HTTPS URLs without user information.
 * LibreOutbox never fetches them (no SSRF): the dashboard shows the home page as a link and the
 * logo only as an {@code <img>}, so a hostile document cannot inject markup or script.
 */
public final class ClientMetadataValidator {
    private static final int MAX_NAME = 200;
    private static final int MAX_URI = 1000;
    private static final int MAX_SOFTWARE = 100;
    private static final Set<String> AUTH_METHODS = Set.of("none", "private_key_jwt");

    private ClientMetadataValidator() {}

    /** Validates a fetched metadata document; its client_id must equal the document URL. */
    public static ClientMetadata document(Map<String, Object> document, String url) {
        if (!url.equals(document.get("client_id"))) {
            throw invalidMetadata("client_id must equal the metadata document URL");
        }

        List<String> redirectUris = redirectUris(document.get("redirect_uris"));
        requireAuthMethod(document.get("token_endpoint_auth_method"));
        requireValue(document.get("grant_types"), "authorization_code", "grant_types");
        requireValue(document.get("response_types"), "code", "response_types");
        String name = optionalText(document.get("client_name"), MAX_NAME, "client_name");

        if (name == null) {
            throw invalidMetadata("client_name is required");
        }

        return new ClientMetadata(
                name,
                optionalHttpsUri(document.get("client_uri"), "client_uri"),
                optionalHttpsUri(document.get("logo_uri"), "logo_uri"),
                redirectUris,
                optionalText(document.get("software_id"), MAX_SOFTWARE, "software_id"),
                optionalText(document.get("software_version"), MAX_SOFTWARE, "software_version"));
    }

    private static List<String> redirectUris(Object value) {
        if (!(value instanceof List<?> list)
                || list.isEmpty()
                || list.size() > RedirectUriPolicy.MAX_URIS) {
            throw new OAuthException(
                    OAuthError.INVALID_REDIRECT_URI,
                    "redirect_uris must list 1 to " + RedirectUriPolicy.MAX_URIS + " URIs");
        }

        for (Object uri : list) {
            if (!(uri instanceof String text) || !RedirectUriPolicy.isAllowed(text)) {
                throw new OAuthException(
                        OAuthError.INVALID_REDIRECT_URI,
                        "redirect URIs must use HTTPS or loopback HTTP, without fragment");
            }
        }

        return list.stream().map(String.class::cast).distinct().toList();
    }

    private static void requireAuthMethod(Object value) {
        if (value != null && !(value instanceof String text && AUTH_METHODS.contains(text))) {
            throw invalidMetadata(
                    "token_endpoint_auth_method must be none: clients authenticate with PKCE");
        }
    }

    /**
     * Requires {@code required} in the list and ignores any other value. Real clients list grant
     * and response types they use with other servers (VS Code adds the device code grant, Claude
     * the JWT bearer grant); this server only ever issues authorization codes and refresh tokens,
     * and the token endpoint rejects every other grant type.
     */
    private static void requireValue(Object value, String required, String field) {
        if (value == null) {
            return;
        }

        if (!(value instanceof List<?> list) || !list.contains(required)) {
            throw invalidMetadata(field + " must contain " + required);
        }
    }

    private static String optionalText(Object value, int maxLength, String field) {
        if (value == null) {
            return null;
        }

        if (!(value instanceof String text) || text.isBlank() || text.length() > maxLength) {
            throw invalidMetadata(field + " must be text of at most " + maxLength + " characters");
        }

        return text.strip();
    }

    private static String optionalHttpsUri(Object value, String field) {
        String text = optionalText(value, MAX_URI, field);

        if (text == null) {
            return null;
        }

        try {
            URI uri = new URI(text);

            if (uri.getScheme() == null
                    || !"https".equals(uri.getScheme().toLowerCase(Locale.ROOT))
                    || uri.getHost() == null
                    || uri.getRawUserInfo() != null) {
                throw invalidMetadata(field + " must be an HTTPS URL without credentials");
            }

            return text;
        } catch (URISyntaxException exception) {
            throw invalidMetadata(field + " must be an HTTPS URL");
        }
    }

    private static OAuthException invalidMetadata(String description) {
        return new OAuthException(OAuthError.INVALID_CLIENT_METADATA, description);
    }
}
