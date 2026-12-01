// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.service;

import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.oauth.config.OAuthProperties;
import com.libreoutbox.oauth.engine.OAuthTokens;
import com.libreoutbox.oauth.entity.OAuthAccessToken;
import com.libreoutbox.oauth.model.AccessTokenClaims;
import com.libreoutbox.oauth.model.IssuedAccessToken;
import com.libreoutbox.oauth.model.OAuthScopes;
import com.libreoutbox.oauth.repository.OAuthAccessTokenRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Issues and verifies access tokens: opaque random values (256 bits, {@code loat_} prefix) of which
 * only the SHA-256 hash is stored, bound to one grant and to the MCP server as their only audience
 * (RFC 8707). The token names no workspace; whether the grant is still active, and which workspaces
 * it may use, is checked by the caller on every request.
 *
 * <p>Clients treat access tokens as opaque (OAuth 2.1, MCP authorization), and only LibreOutbox
 * verifies them, so a signed JWT would add a signing key to manage and public-key cryptography that
 * a quantum computer could forge, but nothing a client could use. A lookup by hash costs one
 * unique-index read per request, next to the grant check that runs anyway.
 */
@Service
public class AccessTokenService {
    /** Real tokens are 48 characters; anything much longer is not ours. */
    private static final int MAX_TOKEN_LENGTH = 256;

    private final OAuthAccessTokenRepository tokens;
    private final Duration ttl;
    private final Clock clock;

    public AccessTokenService(
            OAuthAccessTokenRepository tokens, OAuthProperties properties, Clock clock) {
        this.tokens = tokens;
        this.ttl = properties.accessTokenTtl();
        this.clock = clock;
    }

    /** Issues a token of the grant for {@code resource}; joins the caller's transaction. */
    @Transactional
    public IssuedAccessToken issue(UUID grantId, String resource, Set<Permission> scopes) {
        String token = OAuthTokens.accessToken();
        tokens.save(
                new OAuthAccessToken(
                        grantId,
                        Hashes.sha256Hex(token),
                        resource,
                        OAuthScopes.format(scopes),
                        clock.instant().plus(ttl)));

        return new IssuedAccessToken(token, ttl.toSeconds());
    }

    /**
     * The grant and scopes of a token issued by LibreOutbox for {@code resource}, or empty when the
     * token is unknown, malformed, expired, or meant for another audience.
     */
    @Transactional(readOnly = true)
    public Optional<AccessTokenClaims> verify(String token, String resource) {
        if (token == null
                || token.length() > MAX_TOKEN_LENGTH
                || !token.startsWith(OAuthTokens.ACCESS_TOKEN_PREFIX)) {
            return Optional.empty();
        }

        Instant now = clock.instant();

        return tokens.findByTokenHash(Hashes.sha256Hex(token))
                .filter(stored -> stored.getResource().equals(resource))
                .filter(stored -> now.isBefore(stored.getExpiresAt()))
                .map(stored ->
                        new AccessTokenClaims(
                                stored.getGrantId(), OAuthScopes.parse(stored.getScopes())));
    }
}
