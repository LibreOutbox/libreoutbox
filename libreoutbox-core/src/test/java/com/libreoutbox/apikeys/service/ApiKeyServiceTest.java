// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.apikeys.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.apikeys.api.dto.CreateApiKeyRequest;
import com.libreoutbox.apikeys.entity.ApiKey;
import com.libreoutbox.apikeys.repository.ApiKeyRepository;
import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.directory.WorkspaceDirectory;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.security.PrincipalType;
import com.libreoutbox.common.security.Role;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ApiKeyServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();

    @Mock private ApiKeyRepository keys;
    @Mock private AuditService audit;
    @Mock private WorkspaceDirectory workspaces;

    @BeforeEach
    void activeWorkspace() {
        lenient().when(workspaces.isActive(WORKSPACE)).thenReturn(true);
    }

    private ApiKeyService service() {
        return new ApiKeyService(keys, audit, workspaces, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void given_ownerWithPermission_when_create_then_secretIsPrefixedAndOnlyItsHashIsStored() {
        // GIVEN
        when(keys.saveAndFlush(any(ApiKey.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        LibreOutboxPrincipal owner =
                LibreOutboxPrincipal.user(USER).inWorkspace(WORKSPACE, Role.OWNER);

        // WHEN
        var created =
                service()
                        .create(
                                owner,
                                new CreateApiKeyRequest(
                                        "CI", Set.of("contacts:read", "messages:send"), null));

        // THEN
        assertThat(created.secret()).startsWith("lo_").hasSize(46);
        assertThat(created.apiKey().prefix()).isEqualTo(created.secret().substring(0, 10));
        assertThat(created.apiKey().scopes()).containsExactly("contacts:read", "messages:send");
        assertThat(created.toString()).doesNotContain(created.secret());
        verify(audit).record(WORKSPACE, "api_key.created", "api_key", null);
    }

    @Test
    void given_scopeNotHeldByCreator_when_create_then_rejected() {
        // GIVEN
        LibreOutboxPrincipal viewer =
                LibreOutboxPrincipal.user(USER).inWorkspace(WORKSPACE, Role.VIEWER);

        // WHEN
        // THEN
        assertThatThrownBy(() ->
                        service()
                                .create(
                                        viewer,
                                        new CreateApiKeyRequest(
                                                "x", Set.of("contacts:write"), null)))
                .isInstanceOf(ApiException.class)
                .satisfies(error ->
                        assertThat(((ApiException) error).fieldErrors().getFirst().code())
                                .isEqualTo("NOT_HELD"));
    }

    @Test
    void given_validSecret_when_authenticate_then_principalCarriesWorkspaceAndScopes() {
        // GIVEN
        ApiKey key =
                new ApiKey(
                        WORKSPACE,
                        "CI",
                        "lo_abcdefg",
                        Hashes.sha256Hex("lo_secret"),
                        "contacts:read messages:send",
                        USER,
                        null);
        when(keys.findByKeyHash(Hashes.sha256Hex("lo_secret"))).thenReturn(Optional.of(key));

        // WHEN
        Optional<LibreOutboxPrincipal> principal = service().authenticate("lo_secret");

        // THEN
        assertThat(principal)
                .get()
                .satisfies(p -> {
                    assertThat(p.type()).isEqualTo(PrincipalType.API_KEY);
                    assertThat(p.workspaceId()).isEqualTo(WORKSPACE);
                    assertThat(p.permissions())
                            .containsExactlyInAnyOrder(
                                    Permission.CONTACTS_READ, Permission.MESSAGES_SEND);
                });
        verify(keys).touch(key.getId(), NOW, NOW.minusSeconds(60));
    }

    @Test
    void given_expiredOrRevokedKey_when_authenticate_then_empty() {
        // GIVEN
        ApiKey expired =
                new ApiKey(
                        WORKSPACE, "old", "lo_x", "h1", "contacts:read", USER, NOW.minusSeconds(1));
        ApiKey revoked = new ApiKey(WORKSPACE, "rev", "lo_y", "h2", "contacts:read", USER, null);
        revoked.setRevokedAt(NOW.minusSeconds(60));
        when(keys.findByKeyHash(Hashes.sha256Hex("lo_expired"))).thenReturn(Optional.of(expired));
        when(keys.findByKeyHash(Hashes.sha256Hex("lo_revoked"))).thenReturn(Optional.of(revoked));

        // WHEN
        var expiredResult = service().authenticate("lo_expired");
        var revokedResult = service().authenticate("lo_revoked");

        // THEN
        assertThat(expiredResult).isEmpty();
        assertThat(revokedResult).isEmpty();
    }

    @Test
    void given_keyOfDeletedWorkspace_when_authenticate_then_empty() {
        // GIVEN
        when(keys.findByKeyHash(Hashes.sha256Hex("lo_deleted")))
                .thenReturn(
                        Optional.of(
                                new ApiKey(
                                        WORKSPACE,
                                        "CI",
                                        "lo_deleted",
                                        Hashes.sha256Hex("lo_deleted"),
                                        "contacts:read",
                                        USER,
                                        null)));
        when(workspaces.isActive(WORKSPACE)).thenReturn(false);

        // WHEN
        Optional<LibreOutboxPrincipal> principal = service().authenticate("lo_deleted");

        // THEN
        assertThat(principal).isEmpty();
        verify(keys, never()).touch(any(), any(), any());
    }

    @Test
    void given_malformedSecret_when_authenticate_then_emptyWithoutLookup() {
        // WHEN
        var noPrefix = service().authenticate("sk_live_abc");
        var tooLong = service().authenticate("lo_" + "x".repeat(200));
        var nullSecret = service().authenticate(null);

        // THEN
        assertThat(noPrefix).isEmpty();
        assertThat(tooLong).isEmpty();
        assertThat(nullSecret).isEmpty();
    }

    @Test
    void given_activeKey_when_revoke_then_revokedAndAudited() {
        // GIVEN
        UUID id = UUID.randomUUID();
        ApiKey key = new ApiKey(WORKSPACE, "CI", "lo_x", "h1", "contacts:read", USER, null);
        when(keys.findByIdAndWorkspaceId(id, WORKSPACE)).thenReturn(Optional.of(key));

        // WHEN
        service().revoke(WORKSPACE, id);

        // THEN
        assertThat(key.getRevokedAt()).isEqualTo(NOW);
        verify(audit).record(WORKSPACE, "api_key.revoked", "api_key", id);
    }

    @Test
    void given_revokedKey_when_revokeAgain_then_notAuditedTwice() {
        // GIVEN
        UUID id = UUID.randomUUID();
        ApiKey key = new ApiKey(WORKSPACE, "CI", "lo_x", "h1", "contacts:read", USER, null);
        key.setRevokedAt(NOW.minusSeconds(60));
        when(keys.findByIdAndWorkspaceId(id, WORKSPACE)).thenReturn(Optional.of(key));

        // WHEN
        service().revoke(WORKSPACE, id);

        // THEN
        assertThat(key.getRevokedAt()).isEqualTo(NOW.minusSeconds(60));
        verify(audit, never()).record(any(), any(), any(), any());
    }

    @Test
    void given_unknownKey_when_revoke_then_notFound() {
        // GIVEN
        UUID id = UUID.randomUUID();
        when(keys.findByIdAndWorkspaceId(id, WORKSPACE)).thenReturn(Optional.empty());

        // WHEN
        // THEN
        assertThatThrownBy(() -> service().revoke(WORKSPACE, id)).isInstanceOf(ApiException.class);
    }

    @Test
    void given_recentlyUsedKey_when_authenticate_then_lastUsedIsNotRewritten() {
        // GIVEN
        ApiKey key = new ApiKey(WORKSPACE, "CI", "lo_abc", "hash", "contacts:read", USER, null);
        key.setLastUsedAt(NOW.minusSeconds(10));
        when(keys.findByKeyHash(Hashes.sha256Hex("lo_recent"))).thenReturn(Optional.of(key));

        // WHEN
        service().authenticate("lo_recent");

        // THEN
        verify(keys, never()).touch(any(), any(), any());
    }
}
