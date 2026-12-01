// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.service;

import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.oauth.api.dto.TokenResponse;
import com.libreoutbox.oauth.config.OAuthEndpoints;
import com.libreoutbox.oauth.config.OAuthProperties;
import com.libreoutbox.oauth.engine.OAuthTokens;
import com.libreoutbox.oauth.engine.Pkce;
import com.libreoutbox.oauth.entity.OAuthAuthorizationRequest;
import com.libreoutbox.oauth.entity.OAuthClient;
import com.libreoutbox.oauth.entity.OAuthGrant;
import com.libreoutbox.oauth.entity.OAuthRefreshToken;
import com.libreoutbox.oauth.model.AccessTokenClaims;
import com.libreoutbox.oauth.model.AuthorizationRequestStatus;
import com.libreoutbox.oauth.model.GrantRevocationReason;
import com.libreoutbox.oauth.model.IssuedAccessToken;
import com.libreoutbox.oauth.model.OAuthError;
import com.libreoutbox.oauth.model.OAuthException;
import com.libreoutbox.oauth.model.OAuthScopes;
import com.libreoutbox.oauth.model.TokenRequest;
import com.libreoutbox.oauth.model.WorkspaceIdList;
import com.libreoutbox.oauth.repository.OAuthAuthorizationRequestRepository;
import com.libreoutbox.oauth.repository.OAuthGrantRepository;
import com.libreoutbox.oauth.repository.OAuthRefreshTokenRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The token endpoint (authorization code and refresh token grants) and token revocation (RFC 7009).
 * Codes and refresh tokens are single-use and locked while they are redeemed, so concurrent
 * requests on several nodes redeem each at most once. Presenting a redeemed code or a rotated
 * refresh token again revokes the grant (OAuth 2.1 sections 4.1.3 and 4.3.1); those transactions
 * commit even though the request fails, which is why {@link OAuthException} does not roll back.
 */
@Service
public class TokenService {
    public static final String AUTHORIZATION_CODE = "authorization_code";
    public static final String REFRESH_TOKEN = "refresh_token";
    private static final String USER_DISABLED = "The user account is disabled.";

    private final OAuthAuthorizationRequestRepository requests;
    private final OAuthGrantRepository grants;
    private final OAuthRefreshTokenRepository refreshTokens;
    private final OAuthClientService clients;
    private final GrantService grantService;
    private final AccessTokenService accessTokens;
    private final OAuthEndpoints endpoints;
    private final OAuthProperties properties;
    private final Clock clock;

    public TokenService(
            OAuthAuthorizationRequestRepository requests,
            OAuthGrantRepository grants,
            OAuthRefreshTokenRepository refreshTokens,
            OAuthClientService clients,
            GrantService grantService,
            AccessTokenService accessTokens,
            OAuthEndpoints endpoints,
            OAuthProperties properties,
            Clock clock) {
        this.requests = requests;
        this.grants = grants;
        this.refreshTokens = refreshTokens;
        this.clients = clients;
        this.grantService = grantService;
        this.accessTokens = accessTokens;
        this.endpoints = endpoints;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(noRollbackFor = OAuthException.class)
    public TokenResponse token(TokenRequest request) {
        if (AUTHORIZATION_CODE.equals(request.grantType())) {
            return exchangeCode(request);
        }

        if (REFRESH_TOKEN.equals(request.grantType())) {
            return refresh(request);
        }

        throw new OAuthException(
                OAuthError.UNSUPPORTED_GRANT_TYPE,
                "Supported grant types: authorization_code, refresh_token.");
    }

    /**
     * Revokes the grant of a refresh or access token issued to {@code clientId}. Unknown tokens are
     * ignored, as RFC 7009 requires.
     */
    @Transactional
    public void revoke(String token, String clientId) {
        if (token == null || token.isBlank() || clientId == null) {
            return;
        }

        Optional<OAuthGrant> grant =
                token.startsWith(OAuthTokens.REFRESH_TOKEN_PREFIX)
                        ? refreshTokens
                                .findByTokenHash(Hashes.sha256Hex(token))
                                .flatMap(t -> grants.findLockedById(t.getGrantId()))
                        : accessTokens
                                .verify(token, endpoints.mcpResource())
                                .map(AccessTokenClaims::grantId)
                                .flatMap(grants::findLockedById);

        grant.filter(g -> issuedTo(g, clientId))
                .ifPresent(g -> grantService.revoke(g, GrantRevocationReason.CLIENT));
    }

    private TokenResponse exchangeCode(TokenRequest request) {
        require(request.code(), "code");
        require(request.clientId(), "client_id");
        require(request.codeVerifier(), "code_verifier");

        OAuthAuthorizationRequest authorization =
                requests.findLockedByCodeHash(Hashes.sha256Hex(request.code()))
                        .orElseThrow(() -> invalidGrant("The authorization code is invalid."));

        if (authorization.getStatus() == AuthorizationRequestStatus.EXCHANGED) {
            revokeReusedCode(authorization);

            throw invalidGrant("The authorization code was already used.");
        }

        Instant now = clock.instant();
        boolean valid =
                authorization.getStatus() == AuthorizationRequestStatus.APPROVED
                        && now.isBefore(authorization.getExpiresAt())
                        && authorization.getClientIdentifier().equals(request.clientId())
                        && (request.redirectUri() == null
                                || authorization.getRedirectUri().equals(request.redirectUri()))
                        && Pkce.matches(request.codeVerifier(), authorization.getCodeChallenge());

        if (!valid) {
            throw invalidGrant(
                    "The authorization code is invalid, expired or was issued for"
                            + " another client, redirect URI or code verifier.");
        }

        requireResource(request.resource());
        OAuthClient client =
                clients.find(request.clientId())
                        .orElseThrow(() ->
                                new OAuthException(
                                        OAuthError.INVALID_CLIENT,
                                        "The client is not registered."));
        Set<UUID> workspaceIds = WorkspaceIdList.parse(authorization.getGrantedWorkspaceIds());

        if (!grantService.isUserActive(authorization.getUserId())) {
            throw invalidGrant(USER_DISABLED);
        }

        if (!grantService.isMemberOfAny(authorization.getUserId(), workspaceIds)) {
            throw invalidGrant("The user is no longer a member of any granted workspace.");
        }

        OAuthGrant grant =
                grantService.connect(
                        client.getId(),
                        authorization.getUserId(),
                        authorization.getGrantedScopes(),
                        workspaceIds,
                        authorization.getResource(),
                        now.plus(properties.refreshTokenTtl()));
        authorization.setStatus(AuthorizationRequestStatus.EXCHANGED);
        authorization.setGrantId(grant.getId());
        clients.touch(client.getId());

        return issue(grant, OAuthScopes.parse(grant.getScopes()));
    }

    private TokenResponse refresh(TokenRequest request) {
        require(request.refreshToken(), "refresh_token");
        require(request.clientId(), "client_id");

        OAuthRefreshToken token =
                refreshTokens
                        .findLockedByTokenHash(Hashes.sha256Hex(request.refreshToken()))
                        .orElseThrow(() -> invalidGrant("The refresh token is invalid."));
        OAuthGrant grant =
                grants.findLockedById(token.getGrantId())
                        .orElseThrow(() -> invalidGrant("The refresh token is invalid."));
        Instant now = clock.instant();

        if (token.getUsedAt() != null) {
            grantService.revoke(grant, GrantRevocationReason.REFRESH_TOKEN_REUSE);

            throw invalidGrant("The refresh token was already used; the grant is revoked.");
        }

        if (!now.isBefore(token.getExpiresAt()) || !grant.isActive(now)) {
            throw invalidGrant("The refresh token has expired or was revoked.");
        }

        OAuthClient client =
                clients.findById(grant.getClientId())
                        .filter(c -> c.getClientId().equals(request.clientId()))
                        .orElseThrow(() ->
                                invalidGrant("The refresh token was issued to another client."));
        requireResource(request.resource());

        if (!grantService.isUserActive(grant.getUserId())) {
            throw invalidGrant(USER_DISABLED);
        }

        if (!grantService.hasMemberWorkspace(grant)) {
            throw invalidGrant("The user is no longer a member of any granted workspace.");
        }

        Set<Permission> scopes = narrowedScopes(token, request.scope());

        token.setUsedAt(now);
        grant.setExpiresAt(now.plus(properties.refreshTokenTtl()));
        clients.touch(client.getId());

        return issue(grant, scopes);
    }

    private TokenResponse issue(OAuthGrant grant, Set<Permission> scopes) {
        String refreshToken = OAuthTokens.refreshToken();
        refreshTokens.save(
                new OAuthRefreshToken(
                        grant.getId(),
                        Hashes.sha256Hex(refreshToken),
                        OAuthScopes.format(scopes),
                        grant.getExpiresAt()));
        IssuedAccessToken accessToken =
                accessTokens.issue(grant.getId(), grant.getResource(), scopes);

        return new TokenResponse(
                accessToken.value(),
                "Bearer",
                accessToken.expiresIn(),
                refreshToken,
                OAuthScopes.format(scopes));
    }

    private void revokeReusedCode(OAuthAuthorizationRequest authorization) {
        if (authorization.getGrantId() != null) {
            grants.findLockedById(authorization.getGrantId())
                    .ifPresent(g -> grantService.revoke(g, GrantRevocationReason.CODE_REUSE));
        }
    }

    private static Set<Permission> narrowedScopes(OAuthRefreshToken token, String scope) {
        Set<Permission> current = OAuthScopes.parse(token.getScopes());

        if (scope == null || scope.isBlank()) {
            return current;
        }

        Set<Permission> requested = OAuthScopes.parse(scope);

        if (requested.isEmpty() || !current.containsAll(requested)) {
            throw new OAuthException(
                    OAuthError.INVALID_SCOPE, "The requested scope exceeds the granted scope.");
        }

        return requested;
    }

    private void requireResource(String resource) {
        if (resource != null && !endpoints.isMcpResource(resource)) {
            throw new OAuthException(
                    OAuthError.INVALID_TARGET, "resource must be the MCP server URL.");
        }
    }

    private boolean issuedTo(OAuthGrant grant, String clientId) {
        return clients.findById(grant.getClientId())
                .map(c -> c.getClientId().equals(clientId))
                .orElse(false);
    }

    private static void require(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new OAuthException(OAuthError.INVALID_REQUEST, name + " is required.");
        }
    }

    private static OAuthException invalidGrant(String description) {
        return new OAuthException(OAuthError.INVALID_GRANT, description);
    }
}
