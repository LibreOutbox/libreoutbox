// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.libreoutbox.oauth.entity.OAuthClient;
import com.libreoutbox.oauth.entity.OAuthGrant;
import com.libreoutbox.oauth.entity.OAuthGrantWorkspaceKey;
import com.libreoutbox.oauth.repository.OAuthClientRepository;
import com.libreoutbox.oauth.repository.OAuthGrantRepository;
import com.libreoutbox.oauth.repository.OAuthGrantWorkspaceRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class OAuthClientNamesTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID GRANT = UUID.randomUUID();

    private final OAuthGrantRepository grants = mock(OAuthGrantRepository.class);
    private final OAuthGrantWorkspaceRepository grantWorkspaces =
            mock(OAuthGrantWorkspaceRepository.class);
    private final OAuthClientRepository clients = mock(OAuthClientRepository.class);
    private final OAuthClientNames names = new OAuthClientNames(grants, grantWorkspaces, clients);

    @Test
    void given_grantOfTheWorkspace_when_clientName_then_theClientsNameIsReturned() {
        // GIVEN
        OAuthClient client = new OAuthClient("https://claude.ai/oauth/client.json");
        ReflectionTestUtils.setField(client, "id", UUID.randomUUID());
        client.setClientName("Claude");
        OAuthGrant grant =
                new OAuthGrant(
                        client.getId(), UUID.randomUUID(), "contacts:read", "r", Instant.now());
        when(grantWorkspaces.existsById(new OAuthGrantWorkspaceKey(GRANT, WORKSPACE)))
                .thenReturn(true);
        when(grants.findById(GRANT)).thenReturn(Optional.of(grant));
        when(clients.findById(client.getId())).thenReturn(Optional.of(client));

        // WHEN
        Optional<String> name = names.clientName(WORKSPACE, GRANT);

        // THEN
        assertThat(name).contains("Claude");
    }

    @Test
    void given_grantWithoutTheWorkspace_when_clientName_then_empty() {
        // GIVEN
        when(grantWorkspaces.existsById(new OAuthGrantWorkspaceKey(GRANT, WORKSPACE)))
                .thenReturn(false);

        // WHEN
        Optional<String> name = names.clientName(WORKSPACE, GRANT);

        // THEN
        assertThat(name).isEmpty();
        verifyNoInteractions(grants, clients);
    }

    @Test
    void given_noWorkspace_when_clientName_then_empty() {
        // WHEN
        // THEN
        assertThat(names.clientName(null, GRANT)).isEmpty();
    }
}
