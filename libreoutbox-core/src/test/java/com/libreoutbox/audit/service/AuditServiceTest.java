// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.libreoutbox.audit.entity.AuditEvent;
import com.libreoutbox.audit.repository.AuditEventRepository;
import com.libreoutbox.common.config.PaginationProperties;
import com.libreoutbox.common.directory.OAuthClientDirectory;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.PrincipalAuthentication;
import com.libreoutbox.common.security.PrincipalType;
import com.libreoutbox.common.security.Role;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.context.SecurityContextHolder;

class AuditServiceTest {
    private static final UUID WORKSPACE = UUID.fromString("0190a000-0000-7000-8000-000000000001");
    private static final UUID USER = UUID.fromString("0190a000-0000-7000-8000-0000000000a1");
    private static final UUID CREDENTIAL = UUID.fromString("0190a000-0000-7000-8000-0000000000b1");

    private final AuditEventRepository events = mock(AuditEventRepository.class);
    private final OAuthClientDirectory clients = mock(OAuthClientDirectory.class);

    @SuppressWarnings("unchecked")
    private final ObjectProvider<OAuthClientDirectory> provider = mock(ObjectProvider.class);

    private final AuditService audit =
            new AuditService(
                    events, mock(PaginationProperties.class), mock(AuditActors.class), provider);

    @AfterEach
    void clearPrincipal() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void given_mcpClient_when_record_then_userAndClientNameAreKept() {
        // GIVEN
        signIn(
                LibreOutboxPrincipal.oauthClient(
                        USER, CREDENTIAL, WORKSPACE, Role.EDITOR, Set.of()));
        when(provider.getIfAvailable()).thenReturn(clients);
        when(clients.clientName(WORKSPACE, CREDENTIAL)).thenReturn(Optional.of("Claude"));

        // WHEN
        audit.record(WORKSPACE, "contact.deleted", "contact", "c-1");

        // THEN
        AuditEvent event = saved();
        assertThat(event.getActorType()).isEqualTo(PrincipalType.OAUTH_CLIENT);
        assertThat(event.getActorId()).isEqualTo(CREDENTIAL);
        assertThat(event.getActorUserId()).isEqualTo(USER);
        assertThat(event.getActorClientName()).isEqualTo("Claude");
    }

    @Test
    void given_noClientDirectory_when_mcpClientRecords_then_clientNameIsUnknown() {
        // GIVEN
        signIn(
                LibreOutboxPrincipal.oauthClient(
                        USER, CREDENTIAL, WORKSPACE, Role.EDITOR, Set.of()));

        // WHEN
        audit.record(WORKSPACE, "contact.deleted", "contact", "c-1");

        // THEN
        assertThat(saved().getActorClientName()).isNull();
    }

    @Test
    void given_apiKey_when_record_then_keyAndCreatorAreKeptWithoutClientName() {
        // GIVEN
        signIn(
                new LibreOutboxPrincipal(
                        PrincipalType.API_KEY, USER, CREDENTIAL, WORKSPACE, null, Set.of()));

        // WHEN
        audit.record(WORKSPACE, "contact.deleted", "contact", "c-1");

        // THEN
        AuditEvent event = saved();
        assertThat(event.getActorId()).isEqualTo(CREDENTIAL);
        assertThat(event.getActorUserId()).isEqualTo(USER);
        assertThat(event.getActorClientName()).isNull();
    }

    @Test
    void given_noPrincipal_when_record_then_systemEventWithoutActor() {
        // WHEN
        audit.record(WORKSPACE, "campaign.completed", "campaign", "c-1");

        // THEN
        AuditEvent event = saved();
        assertThat(event.getActorType()).isNull();
        assertThat(event.getActorId()).isNull();
        assertThat(event.getActorUserId()).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void given_severalTargets_when_recordAll_then_oneBatchWithOneEventPerTarget() {
        // GIVEN
        signIn(LibreOutboxPrincipal.user(USER).inWorkspace(WORKSPACE, Role.ADMIN));
        ArgumentCaptor<List<AuditEvent>> captor = ArgumentCaptor.forClass(List.class);

        // WHEN
        audit.recordAll(WORKSPACE, "grant.workspace_removed", "grant", List.of("a", "b"));

        // THEN
        verify(events).saveAll(captor.capture());
        assertThat(captor.getValue()).extracting(AuditEvent::getTargetId).containsExactly("a", "b");
        assertThat(captor.getValue())
                .allSatisfy(event -> assertThat(event.getActorUserId()).isEqualTo(USER));
    }

    @Test
    void given_noTargets_when_recordAll_then_nothingIsSaved() {
        // WHEN
        audit.recordAll(WORKSPACE, "grant.workspace_removed", "grant", List.of());

        // THEN
        verifyNoInteractions(events);
    }

    private AuditEvent saved() {
        ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
        verify(events).save(captor.capture());

        return captor.getValue();
    }

    private static void signIn(LibreOutboxPrincipal principal) {
        SecurityContextHolder.getContext()
                .setAuthentication(new PrincipalAuthentication(principal));
    }
}
