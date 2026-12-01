// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.service;

import com.libreoutbox.oauth.config.OAuthEndpoints;
import com.libreoutbox.spi.oauth.AccessTokenGrant;
import com.libreoutbox.spi.oauth.AccessTokenResolver;
import java.util.List;
import java.util.Optional;

/**
 * The default {@link AccessTokenResolver}: verifies tokens of the embedded authorization server
 * (signature, issuer, audience, expiry) and then that its grant is still active. Registered by the
 * auto-configuration unless the application declares its own resolver.
 */
public class EmbeddedAccessTokenResolver implements AccessTokenResolver {
    private final AccessTokenService accessTokens;
    private final GrantService grants;
    private final OAuthEndpoints endpoints;

    public EmbeddedAccessTokenResolver(
            AccessTokenService accessTokens, GrantService grants, OAuthEndpoints endpoints) {
        this.accessTokens = accessTokens;
        this.grants = grants;
        this.endpoints = endpoints;
    }

    @Override
    public Optional<AccessTokenGrant> resolve(String accessToken, String resource) {
        return accessTokens.verify(accessToken, resource).flatMap(grants::activeGrant);
    }

    @Override
    public List<String> authorizationServers() {
        return List.of(endpoints.issuer());
    }
}
