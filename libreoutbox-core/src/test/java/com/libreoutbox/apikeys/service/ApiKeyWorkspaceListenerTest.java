// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.apikeys.service;

import static org.mockito.Mockito.verify;

import com.libreoutbox.apikeys.repository.ApiKeyRepository;
import com.libreoutbox.spi.events.WorkspaceDeletedEvent;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ApiKeyWorkspaceListenerTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");

    @Mock private ApiKeyRepository keys;

    @Test
    void given_deletedWorkspace_when_onWorkspaceDeleted_then_itsKeysAreRevokedInBulk() {
        // GIVEN
        UUID workspaceId = UUID.randomUUID();
        ApiKeyWorkspaceListener listener =
                new ApiKeyWorkspaceListener(keys, Clock.fixed(NOW, ZoneOffset.UTC));

        // WHEN
        listener.onWorkspaceDeleted(new WorkspaceDeletedEvent(workspaceId, null));

        // THEN
        verify(keys).revokeAllOfWorkspace(workspaceId, NOW);
    }
}
