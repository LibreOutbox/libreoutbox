// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.spi.oauth;

import java.util.List;
import java.util.Optional;

/**
 * Validates OAuth access tokens presented to LibreOutbox's protected resources (the MCP endpoint)
 * and names the authorization servers that issue them.
 *
 * <p>Core registers the embedded authorization server's resolver by default. A private edition that
 * runs its own authorization server declares its own bean (and usually sets {@code
 * libreoutbox.oauth.enabled=false} to switch the embedded endpoints off).
 *
 * <p>Implementations must verify the signature or look the token up, check expiry and that the
 * token's audience is exactly {@code resource} (RFC 8707), and that the grant was not revoked; a
 * revoked token must resolve to empty. They return the grant's current workspaces, read on every
 * call; LibreOutbox then checks on every tool call that the workspace the tool addresses is one of
 * them and the user's membership and current role in it. Tokens issued for another resource must
 * never be accepted, and the resolver must never forward the token to other services.
 */
public interface AccessTokenResolver {

    /**
     * The grant of a valid access token for {@code resource}, or empty when the token is unknown,
     * malformed, expired, revoked or issued for another audience.
     *
     * @param accessToken the bearer token exactly as presented
     * @param resource the canonical URI of the protected resource being called
     */
    Optional<AccessTokenGrant> resolve(String accessToken, String resource);

    /**
     * Issuer identifiers of the authorization servers that issue tokens for LibreOutbox, in order
     * of preference, as published in the protected resource metadata (RFC 9728). Clients such as
     * Claude only use the first entry.
     */
    List<String> authorizationServers();
}
