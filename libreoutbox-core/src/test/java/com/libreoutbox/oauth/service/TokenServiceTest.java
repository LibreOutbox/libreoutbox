// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.oauth.OAuthTestProperties;
import com.libreoutbox.oauth.engine.Pkce;
import com.libreoutbox.oauth.entity.OAuthAuthorizationRequest;
import com.libreoutbox.oauth.entity.OAuthClient;
import com.libreoutbox.oauth.entity.OAuthGrant;
import com.libreoutbox.oauth.entity.OAuthRefreshToken;
import com.libreoutbox.oauth.model.AuthorizationRequestStatus;
import com.libreoutbox.oauth.model.GrantRevocationReason;
import com.libreoutbox.oauth.model.IssuedAccessToken;
import com.libreoutbox.oauth.model.OAuthError;
import com.libreoutbox.oauth.model.OAuthException;
import com.libreoutbox.oauth.model.TokenRequest;
import com.libreoutbox.oauth.repository.OAuthAuthorizationRequestRepository;
import com.libreoutbox.oauth.repository.OAuthGrantRepository;
import com.libreoutbox.oauth.repository.OAuthRefreshTokenRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class TokenServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final String VERIFIER = "v".repeat(43);
    private static final String REDIRECT = "https://client.example.com/cb";
    private static final String RESOURCE = "https://api.example.com/mcp";

    @Mock private OAuthAuthorizationRequestRepository requests;
    @Mock private OAuthGrantRepository grants;
    @Mock private OAuthRefreshTokenRepository refreshTokens;
    @Mock private OAuthClientService clients;
    @Mock private GrantService grantService;
    @Mock private AccessTokenService accessTokens;

    private final UUID user = UUID.randomUUID();
    private final UUID workspace = UUID.randomUUID();
    private OAuthClient client;
    private TokenService service;

    @BeforeEach
    void setUp() {
        lenient().when(grantService.isUserActive(any())).thenReturn(true);
        client = new OAuthClient("https://client.example.com/metadata.json");
        ReflectionTestUtils.setField(client, "id", UUID.randomUUID());
        client.setRedirectUriList(List.of(REDIRECT));
        service =
                new TokenService(
                        requests,
                        grants,
                        refreshTokens,
                        clients,
                        grantService,
                        accessTokens,
                        OAuthTestProperties.endpoints(),
                        OAuthTestProperties.defaults(),
                        Clock.fixed(NOW, ZoneOffset.UTC));
        lenient()
                .when(accessTokens.issue(any(), anyString(), any()))
                .thenReturn(new IssuedAccessToken("loat_token", 900));
    }

    @Test
    void given_approvedCode_when_exchanged_then_grantAndRotatingTokensAreIssued() {
        // GIVEN
        OAuthAuthorizationRequest request = approvedRequest();
        when(requests.findLockedByCodeHash(Hashes.sha256Hex("loac_code")))
                .thenReturn(Optional.of(request));
        when(clients.find("https://client.example.com/metadata.json"))
                .thenReturn(Optional.of(client));
        when(grantService.isMemberOfAny(user, Set.of(workspace))).thenReturn(true);
        OAuthGrant grant =
                withId(new OAuthGrant(client.getId(), user, "contacts:read", RESOURCE, NOW));
        when(grantService.connect(
                        eq(client.getId()),
                        eq(user),
                        eq("contacts:read"),
                        eq(Set.of(workspace)),
                        eq(RESOURCE),
                        any()))
                .thenReturn(grant);

        // WHEN
        var response = service.token(codeRequest("loac_code", VERIFIER, RESOURCE));

        // THEN
        assertThat(request.getGrantId()).isEqualTo(grant.getId());
        assertThat(response.accessToken()).isEqualTo("loat_token");
        assertThat(response.refreshToken()).startsWith("lort_");
        assertThat(response.scope()).isEqualTo("contacts:read");
        assertThat(request.getStatus()).isEqualTo(AuthorizationRequestStatus.EXCHANGED);
        verify(refreshTokens).save(any(OAuthRefreshToken.class));
    }

    @Test
    void given_userLeftEveryChosenWorkspace_when_exchanged_then_invalidGrantWithoutConnection() {
        // GIVEN
        when(requests.findLockedByCodeHash(anyString())).thenReturn(Optional.of(approvedRequest()));
        when(clients.find("https://client.example.com/metadata.json"))
                .thenReturn(Optional.of(client));
        when(grantService.isMemberOfAny(user, Set.of(workspace))).thenReturn(false);

        // WHEN
        // THEN
        assertThatThrownBy(() -> service.token(codeRequest("loac_code", VERIFIER, null)))
                .extracting(e -> ((OAuthException) e).error())
                .isEqualTo(OAuthError.INVALID_GRANT);
        verify(grantService, never()).connect(any(), any(), any(), any(), any(), any());
    }

    @Test
    void given_redeemedCode_when_exchangedAgain_then_grantIsRevoked() {
        // GIVEN
        OAuthAuthorizationRequest request = approvedRequest();
        request.setStatus(AuthorizationRequestStatus.EXCHANGED);
        OAuthGrant grant =
                withId(new OAuthGrant(client.getId(), user, "contacts:read", RESOURCE, NOW));
        request.setGrantId(grant.getId());
        when(requests.findLockedByCodeHash(anyString())).thenReturn(Optional.of(request));
        when(grants.findLockedById(grant.getId())).thenReturn(Optional.of(grant));

        // WHEN
        // THEN
        assertThatThrownBy(() -> service.token(codeRequest("loac_code", VERIFIER, null)))
                .extracting(e -> ((OAuthException) e).error())
                .isEqualTo(OAuthError.INVALID_GRANT);
        verify(grantService).revoke(grant, GrantRevocationReason.CODE_REUSE);
    }

    @Test
    void given_wrongVerifier_when_exchanged_then_invalidGrantWithoutGrant() {
        // GIVEN
        when(requests.findLockedByCodeHash(anyString())).thenReturn(Optional.of(approvedRequest()));

        // WHEN
        // THEN
        assertThatThrownBy(() -> service.token(codeRequest("loac_code", "w".repeat(43), null)))
                .extracting(e -> ((OAuthException) e).error())
                .isEqualTo(OAuthError.INVALID_GRANT);
        verify(grants, never()).save(any());
    }

    @Test
    void given_otherResource_when_exchanged_then_invalidTarget() {
        // GIVEN
        when(requests.findLockedByCodeHash(anyString())).thenReturn(Optional.of(approvedRequest()));

        // WHEN
        // THEN
        assertThatThrownBy(() ->
                        service.token(
                                codeRequest(
                                        "loac_code", VERIFIER, "https://other.example.com/mcp")))
                .extracting(e -> ((OAuthException) e).error())
                .isEqualTo(OAuthError.INVALID_TARGET);
    }

    @Test
    void given_usedRefreshToken_when_refreshed_then_grantIsRevokedForReuse() {
        // GIVEN
        OAuthGrant grant =
                withId(
                        new OAuthGrant(
                                client.getId(),
                                user,
                                "contacts:read",
                                RESOURCE,
                                NOW.plusSeconds(60)));
        OAuthRefreshToken token =
                new OAuthRefreshToken(grant.getId(), "hash", "contacts:read", NOW.plusSeconds(60));
        token.setUsedAt(NOW.minusSeconds(1));
        when(refreshTokens.findLockedByTokenHash(anyString())).thenReturn(Optional.of(token));
        when(grants.findLockedById(grant.getId())).thenReturn(Optional.of(grant));

        // WHEN
        // THEN
        assertThatThrownBy(() ->
                        service.token(
                                refreshRequest(
                                        "lort_x",
                                        "https://client.example.com/metadata.json",
                                        null)))
                .extracting(e -> ((OAuthException) e).error())
                .isEqualTo(OAuthError.INVALID_GRANT);
        verify(grantService).revoke(grant, GrantRevocationReason.REFRESH_TOKEN_REUSE);
    }

    @Test
    void given_refreshTokenOfAnotherClient_when_refreshed_then_invalidGrant() {
        // GIVEN
        OAuthGrant grant =
                withId(
                        new OAuthGrant(
                                client.getId(),
                                user,
                                "contacts:read",
                                RESOURCE,
                                NOW.plusSeconds(60)));
        OAuthRefreshToken token =
                new OAuthRefreshToken(grant.getId(), "hash", "contacts:read", NOW.plusSeconds(60));
        when(refreshTokens.findLockedByTokenHash(anyString())).thenReturn(Optional.of(token));
        when(grants.findLockedById(grant.getId())).thenReturn(Optional.of(grant));
        when(clients.findById(client.getId())).thenReturn(Optional.of(client));

        // WHEN
        // THEN
        assertThatThrownBy(() ->
                        service.token(
                                refreshRequest(
                                        "lort_x", "https://other.example.com/metadata.json", null)))
                .extracting(e -> ((OAuthException) e).error())
                .isEqualTo(OAuthError.INVALID_GRANT);
        assertThat(token.getUsedAt()).isNull();
    }

    @Test
    void given_validRefreshWithBroaderScope_when_refreshed_then_invalidScope() {
        // GIVEN
        OAuthGrant grant =
                withId(
                        new OAuthGrant(
                                client.getId(),
                                user,
                                "contacts:read",
                                RESOURCE,
                                NOW.plusSeconds(60)));
        OAuthRefreshToken token =
                new OAuthRefreshToken(grant.getId(), "hash", "contacts:read", NOW.plusSeconds(60));
        when(refreshTokens.findLockedByTokenHash(anyString())).thenReturn(Optional.of(token));
        when(grants.findLockedById(grant.getId())).thenReturn(Optional.of(grant));
        when(clients.findById(client.getId())).thenReturn(Optional.of(client));
        when(grantService.hasMemberWorkspace(grant)).thenReturn(true);

        // WHEN
        // THEN
        assertThatThrownBy(() ->
                        service.token(
                                refreshRequest(
                                        "lort_x",
                                        "https://client.example.com/metadata.json",
                                        "contacts:write")))
                .extracting(e -> ((OAuthException) e).error())
                .isEqualTo(OAuthError.INVALID_SCOPE);
    }

    @Test
    void given_unsupportedGrantType_when_token_then_rejected() {
        // GIVEN
        TokenRequest request =
                new TokenRequest("client_credentials", null, null, "c", null, null, null, null);

        // WHEN
        // THEN
        assertThatThrownBy(() -> service.token(request))
                .extracting(e -> ((OAuthException) e).error())
                .isEqualTo(OAuthError.UNSUPPORTED_GRANT_TYPE);
    }

    @Test
    void given_unknownToken_when_revoked_then_nothingHappens() {
        // GIVEN
        when(refreshTokens.findByTokenHash(anyString())).thenReturn(Optional.empty());

        // WHEN
        service.revoke("lort_unknown", "https://client.example.com/metadata.json");
        service.revoke(null, "https://client.example.com/metadata.json");

        // THEN
        verify(grantService, never()).revoke(any(), eq(GrantRevocationReason.CLIENT));
    }

    private OAuthAuthorizationRequest approvedRequest() {
        OAuthAuthorizationRequest request =
                new OAuthAuthorizationRequest(
                        "handle",
                        "https://client.example.com/metadata.json",
                        REDIRECT,
                        "s",
                        Pkce.challengeOf(VERIFIER),
                        "contacts:read",
                        RESOURCE,
                        NOW.plusSeconds(60));
        request.setStatus(AuthorizationRequestStatus.APPROVED);
        request.setUserId(user);
        request.setGrantedWorkspaceIds(workspace.toString());
        request.setGrantedScopes("contacts:read");

        return request;
    }

    private static TokenRequest codeRequest(String code, String verifier, String resource) {
        return new TokenRequest(
                "authorization_code",
                code,
                REDIRECT,
                "https://client.example.com/metadata.json",
                verifier,
                null,
                null,
                resource);
    }

    private static TokenRequest refreshRequest(String token, String clientId, String scope) {
        return new TokenRequest("refresh_token", null, null, clientId, null, token, scope, null);
    }

    private static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());

        return entity;
    }
}
