// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The embedded OAuth 2.1 authorization server that MCP clients (Claude, ChatGPT, IDEs) use to
 * obtain access tokens ({@code libreoutbox.oauth.*}).
 *
 * @param enabled serve the embedded authorization server (discovery, authorization, token, and
 *     revocation endpoints); a private edition with its own authorization server turns it off and
 *     provides an {@code AccessTokenResolver}
 * @param issuer the issuer identifier; empty means the MCP URL ({@code libreoutbox.mcp.url}, or
 *     {@code libreoutbox.public-url} followed by {@code /mcp}), below which the authorization
 *     server's endpoints are served. Clients compare it literally and find its metadata from it
 *     (RFC 8414), so set it only when clients reach the MCP URL under another name
 * @param consentUrl the dashboard page that signs the user in and shows the consent screen; the
 *     authorization endpoint redirects there with {@code ?request=<handle>} (or {@code ?error=})
 * @param accessTokenTtl lifetime of access tokens (opaque values stored as hashes); revocation
 *     takes effect immediately regardless, because every request re-checks the grant
 * @param refreshTokenTtl lifetime of a refresh token; every refresh rotates it and extends the
 *     grant by this period, so a client that is used regularly stays connected
 * @param authorizationCodeTtl lifetime of an authorization code
 * @param authorizationRequestTtl how long the user has to sign in and decide on the consent screen
 * @param clientMetadataDocuments client ID metadata documents (HTTPS URLs as client ids), the only
 *     way clients become known: dynamic client registration (RFC 7591) is not supported
 * @param rateLimits per-node request limits of the public endpoints
 * @param unusedClientRetention stored clients without any grant (a consent screen was opened but
 *     never approved) are deleted after this period; their document is fetched again when needed
 */
@Validated
@ConfigurationProperties(prefix = "libreoutbox.oauth")
public record OAuthProperties(
        @DefaultValue("true") boolean enabled,
        String issuer,
        @DefaultValue("http://localhost:3000/oauth/consent") @NotNull String consentUrl,
        @DefaultValue("PT15M") @NotNull Duration accessTokenTtl,
        @DefaultValue("P30D") @NotNull Duration refreshTokenTtl,
        @DefaultValue("PT1M") @NotNull Duration authorizationCodeTtl,
        @DefaultValue("PT15M") @NotNull Duration authorizationRequestTtl,
        @DefaultValue @Valid ClientMetadataDocuments clientMetadataDocuments,
        @DefaultValue @Valid RateLimits rateLimits,
        @DefaultValue("P7D") @NotNull Duration unusedClientRetention) {

    /**
     * Client ID metadata documents: the authorization server fetches the client's metadata from its
     * HTTPS client id when a signed-in user opens the consent screen, never for anonymous requests.
     * Fetches are limited per document, per document host and per user, so neither a user nor a
     * hostile client id can make the server fetch in a loop (limits are per node). The stored
     * client is the cache of its document.
     *
     * @param allowedHosts host names whose documents are accepted; empty accepts every host
     * @param fetchTimeout connect and read timeout of a fetch
     * @param maxBytes largest accepted document
     * @param refreshAfter a stored document is reused for this period, then fetched again when a
     *     user next opens the consent screen
     * @param fetchCooldown one document is fetched at most once per this period, so a document that
     *     could not be fetched or was invalid is not fetched again right away
     * @param fetchesPerHostPerHour fetches of documents on one host per hour, across users
     * @param fetchesPerUserPerHour fetches one user may trigger per hour
     */
    public record ClientMetadataDocuments(
            @DefaultValue List<String> allowedHosts,
            @DefaultValue("PT3S") @NotNull Duration fetchTimeout,
            @DefaultValue("16384") @Min(1024) @Max(1048576) int maxBytes,
            @DefaultValue("P1D") @NotNull Duration refreshAfter,
            @DefaultValue("PT1M") @NotNull Duration fetchCooldown,
            @DefaultValue("60") @Min(1) int fetchesPerHostPerHour,
            @DefaultValue("20") @Min(1) int fetchesPerUserPerHour) {}

    /**
     * Requests per client address and minute, per node.
     *
     * @param tokenRequestsPerMinute token and revocation requests
     * @param authorizationRequestsPerMinute authorization requests
     */
    public record RateLimits(
            @DefaultValue("60") @Min(1) int tokenRequestsPerMinute,
            @DefaultValue("30") @Min(1) int authorizationRequestsPerMinute) {}
}
