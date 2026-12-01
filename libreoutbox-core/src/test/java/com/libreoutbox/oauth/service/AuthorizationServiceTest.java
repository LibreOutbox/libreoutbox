// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.when;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.security.WorkspaceRoleLookup;
import com.libreoutbox.oauth.OAuthTestProperties;
import com.libreoutbox.oauth.api.dto.AuthorizationDecisionRequest;
import com.libreoutbox.oauth.entity.OAuthAuthorizationRequest;
import com.libreoutbox.oauth.entity.OAuthClient;
import com.libreoutbox.oauth.model.AuthorizationRequestStatus;
import com.libreoutbox.oauth.repository.OAuthAuthorizationRequestRepository;
import com.libreoutbox.workspaces.service.WorkspaceService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

@ExtendWith(MockitoExtension.class)
class AuthorizationServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final String CLIENT_ID = "https://chatgpt.com/oauth/client.json";
    private static final String REDIRECT = "https://chatgpt.com/connector_platform_oauth_redirect";
    private static final String HANDLE = "handle";

    @Mock private OAuthAuthorizationRequestRepository requests;
    @Mock private OAuthClientService clients;
    @Mock private WorkspaceService workspaces;
    @Mock private WorkspaceRoleLookup roles;
    @Mock private GrantService grants;
    @Mock private AuditService audit;
    @Mock private PlatformTransactionManager transactionManager;

    private final UUID user = UUID.randomUUID();
    private AuthorizationService service;

    @BeforeEach
    void setUp() {
        service =
                new AuthorizationService(
                        requests,
                        clients,
                        workspaces,
                        roles,
                        grants,
                        audit,
                        OAuthTestProperties.endpoints(),
                        OAuthTestProperties.defaults(),
                        Clock.fixed(NOW, ZoneOffset.UTC),
                        transactionManager);
    }

    @Test
    void given_pendingRequest_when_decide_then_clientIsResolvedBeforeTheLockingTransaction() {
        // GIVEN
        OAuthAuthorizationRequest request = pendingRequest();
        when(requests.findByHandleHash(Hashes.sha256Hex(HANDLE))).thenReturn(Optional.of(request));
        when(requests.findLockedByHandleHash(Hashes.sha256Hex(HANDLE)))
                .thenReturn(Optional.of(request));
        when(clients.resolveForConsent(CLIENT_ID, user)).thenReturn(client());
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        // WHEN
        String redirect =
                service.decide(HANDLE, user, new AuthorizationDecisionRequest(false, null, null));

        // THEN
        assertThat(redirect).startsWith(REDIRECT).contains("error=access_denied");
        assertThat(request.getStatus()).isEqualTo(AuthorizationRequestStatus.DENIED);
        InOrder order = inOrder(clients, transactionManager, requests);
        order.verify(clients).resolveForConsent(CLIENT_ID, user);
        order.verify(transactionManager).getTransaction(any());
        order.verify(requests).findLockedByHandleHash(Hashes.sha256Hex(HANDLE));
        order.verify(transactionManager).commit(any());
    }

    @Test
    void given_requestDecidedWhileClientWasResolved_when_decide_then_conflict() {
        // GIVEN
        OAuthAuthorizationRequest decided = pendingRequest();
        decided.setStatus(AuthorizationRequestStatus.DENIED);
        when(requests.findByHandleHash(Hashes.sha256Hex(HANDLE)))
                .thenReturn(Optional.of(pendingRequest()));
        when(requests.findLockedByHandleHash(Hashes.sha256Hex(HANDLE)))
                .thenReturn(Optional.of(decided));
        when(clients.resolveForConsent(CLIENT_ID, user)).thenReturn(client());
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        // WHEN
        // THEN
        assertThatThrownBy(() ->
                        service.decide(
                                HANDLE, user, new AuthorizationDecisionRequest(false, null, null)))
                .isInstanceOf(ApiException.class);
    }

    private static OAuthAuthorizationRequest pendingRequest() {
        return new OAuthAuthorizationRequest(
                Hashes.sha256Hex(HANDLE),
                CLIENT_ID,
                REDIRECT,
                "state",
                "challenge",
                "contacts:read",
                "https://api.example.com/mcp",
                NOW.plusSeconds(600));
    }

    private static OAuthClient client() {
        OAuthClient client = new OAuthClient(CLIENT_ID);
        client.setRedirectUriList(List.of(REDIRECT));

        return client;
    }
}
