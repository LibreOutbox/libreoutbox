// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.audit.api.dto.AuditActorResponse;
import com.libreoutbox.audit.entity.AuditEvent;
import com.libreoutbox.audit.model.AuditActorType;
import com.libreoutbox.common.directory.ApiKeyDirectory;
import com.libreoutbox.common.directory.ApiKeyDirectory.ApiKeySummary;
import com.libreoutbox.common.directory.UserDirectory;
import com.libreoutbox.common.directory.UserDirectory.UserSummary;
import com.libreoutbox.common.security.PrincipalType;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;

class AuditActorsTest {
    private static final UUID WORKSPACE = UUID.fromString("0190a000-0000-7000-8000-000000000001");
    private static final UUID ADA = UUID.fromString("0190a000-0000-7000-8000-0000000000a1");
    private static final UUID GONE = UUID.fromString("0190a000-0000-7000-8000-0000000000a2");
    private static final UUID KEY = UUID.fromString("0190a000-0000-7000-8000-0000000000b1");
    private static final UUID GRANT = UUID.fromString("0190a000-0000-7000-8000-0000000000c1");

    private final UserDirectory users = mock(UserDirectory.class);
    private final ApiKeyDirectory apiKeys = mock(ApiKeyDirectory.class);

    @SuppressWarnings("unchecked")
    private final ObjectProvider<ApiKeyDirectory> apiKeyProvider = mock(ObjectProvider.class);

    private final AuditActors actors = new AuditActors(users, apiKeyProvider);

    @BeforeEach
    void provideApiKeys() {
        when(apiKeyProvider.getObject()).thenReturn(apiKeys);
    }

    @Test
    void given_pageOfEvents_when_resolve_then_everyActorIsReadableWithOneLookupPerKind() {
        // GIVEN
        when(users.findAll(anyCollection()))
                .thenReturn(Map.of(ADA, new UserSummary(ADA, "ada@example.com", "Ada", true)));
        when(apiKeys.findAll(eq(WORKSPACE), anyCollection()))
                .thenReturn(Map.of(KEY, new ApiKeySummary(KEY, "CI deploys", "lo_AbCdEfG")));
        AuditEvent user = event(PrincipalType.USER, ADA, ADA, null);
        AuditEvent legacyUser = event(PrincipalType.USER, ADA, null, null);
        AuditEvent key = event(PrincipalType.API_KEY, KEY, ADA, null);
        AuditEvent client = event(PrincipalType.OAUTH_CLIENT, GRANT, ADA, "Claude");
        AuditEvent system = event(null, null, null, null);

        // WHEN
        Map<UUID, AuditActorResponse> resolved =
                actors.resolve(WORKSPACE, List.of(user, legacyUser, key, client, system));

        // THEN
        assertThat(resolved.get(user.getId()))
                .isEqualTo(
                        new AuditActorResponse(
                                AuditActorType.USER, ADA, "Ada", "ada@example.com", null, null));
        assertThat(resolved.get(legacyUser.getId())).isEqualTo(resolved.get(user.getId()));
        assertThat(resolved.get(key.getId()))
                .isEqualTo(
                        new AuditActorResponse(
                                AuditActorType.API_KEY,
                                KEY,
                                "CI deploys",
                                null,
                                "lo_AbCdEfG",
                                null));
        assertThat(resolved.get(client.getId()))
                .isEqualTo(
                        new AuditActorResponse(
                                AuditActorType.OAUTH_CLIENT,
                                ADA,
                                "Ada via Claude",
                                "ada@example.com",
                                null,
                                "Claude"));
        assertThat(resolved.get(system.getId()))
                .isEqualTo(
                        new AuditActorResponse(
                                AuditActorType.SYSTEM, null, "System", null, null, null));
        verify(users, times(1)).findAll(Set.of(ADA));
        verify(apiKeys, times(1)).findAll(WORKSPACE, Set.of(KEY));
    }

    @Test
    void given_deletedUserAndKey_when_resolve_then_deletedPlaceholdersWithoutPersonalData() {
        // GIVEN
        when(users.findAll(anyCollection())).thenReturn(Map.of());
        when(apiKeys.findAll(eq(WORKSPACE), anyCollection())).thenReturn(Map.of());
        AuditEvent user = event(PrincipalType.USER, GONE, GONE, null);
        AuditEvent key = event(PrincipalType.API_KEY, KEY, GONE, null);
        AuditEvent client = event(PrincipalType.OAUTH_CLIENT, GRANT, GONE, null);

        // WHEN
        Map<UUID, AuditActorResponse> resolved =
                actors.resolve(WORKSPACE, List.of(user, key, client));

        // THEN
        assertThat(resolved.get(user.getId()).displayName()).isEqualTo("Deleted user");
        assertThat(resolved.get(user.getId()).email()).isNull();
        assertThat(resolved.get(key.getId()).displayName()).isEqualTo("Deleted API key");
        assertThat(resolved.get(key.getId()).apiKeyPrefix()).isNull();
        assertThat(resolved.get(client.getId()).displayName())
                .isEqualTo("Deleted user via an MCP client");
    }

    @Test
    void given_userWithoutDisplayName_when_resolve_then_emailIsTheName() {
        // GIVEN
        when(users.findAll(anyCollection()))
                .thenReturn(Map.of(ADA, new UserSummary(ADA, "ada@example.com", " ", true)));
        AuditEvent user = event(PrincipalType.USER, ADA, ADA, null);

        // WHEN
        Map<UUID, AuditActorResponse> resolved = actors.resolve(WORKSPACE, List.of(user));

        // THEN
        assertThat(resolved.get(user.getId()).displayName()).isEqualTo("ada@example.com");
    }

    private static AuditEvent event(
            PrincipalType type, UUID actorId, UUID actorUserId, String clientName) {
        AuditEvent event =
                new AuditEvent(
                        WORKSPACE,
                        type,
                        actorId,
                        actorUserId,
                        clientName,
                        "contact.deleted",
                        "contact",
                        "x");
        ReflectionTestUtils.setField(event, "id", UUID.randomUUID());

        return event;
    }
}
