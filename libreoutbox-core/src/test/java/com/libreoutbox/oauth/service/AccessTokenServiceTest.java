// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.oauth.OAuthTestProperties;
import com.libreoutbox.oauth.entity.OAuthAccessToken;
import com.libreoutbox.oauth.model.AccessTokenClaims;
import com.libreoutbox.oauth.model.IssuedAccessToken;
import com.libreoutbox.oauth.repository.OAuthAccessTokenRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AccessTokenServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final String RESOURCE = "https://api.example.com/mcp";

    @Mock private OAuthAccessTokenRepository tokens;

    private final UUID grant = UUID.randomUUID();

    private String issuedValue;

    private AccessTokenService service(Instant now) {
        return new AccessTokenService(
                tokens, OAuthTestProperties.defaults(), Clock.fixed(now, ZoneOffset.UTC));
    }

    private OAuthAccessToken issueAndCapture() {
        IssuedAccessToken issued =
                service(NOW).issue(grant, RESOURCE, Set.of(Permission.CONTACTS_READ));
        ArgumentCaptor<OAuthAccessToken> saved = ArgumentCaptor.forClass(OAuthAccessToken.class);
        verify(tokens).save(saved.capture());
        when(tokens.findByTokenHash(Hashes.sha256Hex(issued.value())))
                .thenReturn(Optional.of(saved.getValue()));
        issuedValue = issued.value();

        return saved.getValue();
    }

    @Test
    void given_grant_when_issue_then_opaqueTokenIsReturnedAndOnlyItsHashIsStored() {
        // WHEN
        IssuedAccessToken issued =
                service(NOW).issue(grant, RESOURCE, Set.of(Permission.CONTACTS_READ));

        // THEN
        ArgumentCaptor<OAuthAccessToken> saved = ArgumentCaptor.forClass(OAuthAccessToken.class);
        verify(tokens).save(saved.capture());
        assertThat(issued.value()).startsWith("loat_").hasSize(48).doesNotContain(".");
        assertThat(issued.expiresIn()).isEqualTo(Duration.ofMinutes(15).toSeconds());
        assertThat(saved.getValue().getTokenHash())
                .isEqualTo(Hashes.sha256Hex(issued.value()))
                .doesNotContain(issued.value());
        assertThat(saved.getValue().getGrantId()).isEqualTo(grant);
        assertThat(saved.getValue().getResource()).isEqualTo(RESOURCE);
        assertThat(saved.getValue().getScopes()).isEqualTo("contacts:read");
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
    }

    @Test
    void given_issuedToken_when_verifiedForItsResource_then_grantAndScopesAreReturned() {
        // GIVEN
        issueAndCapture();

        // WHEN
        Optional<AccessTokenClaims> claims = service(NOW).verify(issuedValue, RESOURCE);

        // THEN
        assertThat(claims).contains(new AccessTokenClaims(grant, Set.of(Permission.CONTACTS_READ)));
    }

    @Test
    void given_tokenForAnotherAudience_when_verified_then_rejected() {
        // GIVEN
        issueAndCapture();

        // WHEN
        Optional<AccessTokenClaims> claims =
                service(NOW).verify(issuedValue, "https://other.example.com/mcp");

        // THEN
        assertThat(claims).isEmpty();
    }

    @Test
    void given_expiredToken_when_verified_then_rejected() {
        // GIVEN
        OAuthAccessToken stored = issueAndCapture();

        // WHEN
        Optional<AccessTokenClaims> atExpiry =
                service(stored.getExpiresAt()).verify(issuedValue, RESOURCE);
        Optional<AccessTokenClaims> justBefore =
                service(stored.getExpiresAt().minusSeconds(1)).verify(issuedValue, RESOURCE);

        // THEN
        assertThat(atExpiry).isEmpty();
        assertThat(justBefore).isPresent();
    }

    @Test
    void given_unknownToken_when_verified_then_rejected() {
        // GIVEN
        when(tokens.findByTokenHash(anyString())).thenReturn(Optional.empty());

        // WHEN
        Optional<AccessTokenClaims> claims = service(NOW).verify("loat_unknown", RESOURCE);

        // THEN
        assertThat(claims).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
            strings = {
                "",
                "garbage",
                "lort_refresh-token-is-not-an-access-token",
                "eyJhbGciOiJFUzI1NiJ9.eyJzdWIiOiJ4In0.c2ln"
            })
    void given_malformedOrForeignToken_when_verified_then_rejectedWithoutLookup(String token) {
        // WHEN
        Optional<AccessTokenClaims> claims = service(NOW).verify(token, RESOURCE);

        // THEN
        assertThat(claims).isEmpty();
        verify(tokens, never()).findByTokenHash(anyString());
    }

    @Test
    void given_overlongToken_when_verified_then_rejectedWithoutLookup() {
        // WHEN
        Optional<AccessTokenClaims> claims =
                service(NOW).verify("loat_" + "a".repeat(300), RESOURCE);

        // THEN
        assertThat(claims).isEmpty();
        verify(tokens, never()).findByTokenHash(anyString());
    }
}
