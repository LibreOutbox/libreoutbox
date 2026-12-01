// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.oauth.OAuthTestProperties;
import com.libreoutbox.oauth.entity.OAuthClient;
import com.libreoutbox.oauth.model.OAuthError;
import com.libreoutbox.oauth.model.OAuthException;
import com.libreoutbox.oauth.policy.ClientMetadataFetchLimits;
import com.libreoutbox.oauth.repository.OAuthClientRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OAuthClientServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final String CLIENT_ID = "https://chatgpt.com/oauth/client.json";
    private static final String REDIRECT = "https://chatgpt.com/connector_platform_oauth_redirect";

    @Mock private OAuthClientRepository clients;
    @Mock private ClientMetadataDocumentFetcher fetcher;
    @Mock private ClientMetadataFetchLimits limits;

    private final UUID user = UUID.randomUUID();
    private OAuthClientService service;

    @BeforeEach
    void setUp() {
        service =
                new OAuthClientService(
                        clients,
                        fetcher,
                        limits,
                        OAuthTestProperties.defaults(),
                        Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void given_clientIdThatIsNoUrl_when_resolvingForConsent_then_invalidClientWithoutLookup() {
        // GIVEN
        // WHEN
        // THEN
        assertThatThrownBy(() -> service.resolveForConsent("loc_registered", user))
                .isInstanceOf(OAuthException.class)
                .extracting(e -> ((OAuthException) e).error())
                .isEqualTo(OAuthError.INVALID_CLIENT);
        verify(clients, never()).findByClientId(any());
    }

    @Test
    void given_freshStoredClient_when_resolvingForConsent_then_noFetch() {
        // GIVEN
        OAuthClient stored = stored(NOW.minusSeconds(60));
        when(clients.findByClientId(CLIENT_ID)).thenReturn(Optional.of(stored));

        // WHEN
        OAuthClient resolved = service.resolveForConsent(CLIENT_ID, user);

        // THEN
        assertThat(resolved).isSameAs(stored);
        verify(fetcher, never()).fetch(any());
    }

    @Test
    void given_newDocument_when_resolvingForConsent_then_documentIsFetchedValidatedAndStored() {
        // GIVEN
        when(clients.findByClientId(CLIENT_ID)).thenReturn(Optional.empty());
        when(limits.tryAcquire(CLIENT_ID, user)).thenReturn(true);
        when(fetcher.fetch(CLIENT_ID))
                .thenReturn(
                        Optional.of(
                                Map.of(
                                        "client_id",
                                        CLIENT_ID,
                                        "client_name",
                                        "ChatGPT",
                                        "logo_uri",
                                        "https://chatgpt.com/logo.png",
                                        "redirect_uris",
                                        List.of(REDIRECT))));
        when(clients.save(any(OAuthClient.class))).thenAnswer(i -> i.getArgument(0));

        // WHEN
        OAuthClient resolved = service.resolveForConsent(CLIENT_ID, user);

        // THEN
        assertThat(resolved.getClientName()).isEqualTo("ChatGPT");
        assertThat(resolved.getLogoUri()).isEqualTo("https://chatgpt.com/logo.png");
        assertThat(resolved.redirectUriList()).containsExactly(REDIRECT);
        assertThat(resolved.getMetadataFetchedAt()).isEqualTo(NOW);
    }

    @Test
    void given_staleClientAndLimitReached_when_resolvingForConsent_then_storedClientIsUsed() {
        // GIVEN
        OAuthClient stored = stored(NOW.minusSeconds(3 * 86400));
        when(clients.findByClientId(CLIENT_ID)).thenReturn(Optional.of(stored));
        when(limits.tryAcquire(CLIENT_ID, user)).thenReturn(false);

        // WHEN
        OAuthClient resolved = service.resolveForConsent(CLIENT_ID, user);

        // THEN
        assertThat(resolved).isSameAs(stored);
        verify(fetcher, never()).fetch(any());
    }

    @Test
    void given_unknownClientAndLimitReached_when_resolvingForConsent_then_temporarilyUnavailable() {
        // GIVEN
        when(clients.findByClientId(CLIENT_ID)).thenReturn(Optional.empty());
        when(limits.tryAcquire(CLIENT_ID, user)).thenReturn(false);

        // WHEN
        // THEN
        assertThatThrownBy(() -> service.resolveForConsent(CLIENT_ID, user))
                .isInstanceOf(OAuthException.class)
                .extracting(e -> ((OAuthException) e).error())
                .isEqualTo(OAuthError.TEMPORARILY_UNAVAILABLE);
    }

    @Test
    void given_unknownClientAndFailedFetch_when_resolvingForConsent_then_invalidClient() {
        // GIVEN
        when(clients.findByClientId(CLIENT_ID)).thenReturn(Optional.empty());
        when(limits.tryAcquire(CLIENT_ID, user)).thenReturn(true);
        when(fetcher.fetch(CLIENT_ID)).thenReturn(Optional.empty());

        // WHEN
        // THEN
        assertThatThrownBy(() -> service.resolveForConsent(CLIENT_ID, user))
                .isInstanceOf(OAuthException.class)
                .extracting(e -> ((OAuthException) e).error())
                .isEqualTo(OAuthError.INVALID_CLIENT);
    }

    @Test
    void given_unusedClients_when_cleaningUp_then_oneBatchIsDeleted() {
        // GIVEN
        List<UUID> ids = List.of(UUID.randomUUID());
        when(clients.findUnusedIds(any(), any())).thenReturn(ids);
        when(clients.deleteByIds(ids)).thenReturn(1);

        // WHEN
        int deleted = service.deleteUnused();

        // THEN
        assertThat(deleted).isEqualTo(1);
    }

    private static OAuthClient stored(Instant fetchedAt) {
        OAuthClient client = new OAuthClient(CLIENT_ID);
        client.setClientName("ChatGPT");
        client.setRedirectUriList(List.of(REDIRECT));
        client.setMetadataFetchedAt(fetchedAt);

        return client;
    }
}
