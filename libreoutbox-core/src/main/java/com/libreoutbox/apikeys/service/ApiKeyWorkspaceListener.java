// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.apikeys.service;

import com.libreoutbox.apikeys.repository.ApiKeyRepository;
import com.libreoutbox.spi.events.WorkspaceDeletedEvent;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Revokes every active API key of a deleted workspace in the deleting transaction. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ApiKeyWorkspaceListener {
    private final ApiKeyRepository keys;
    private final Clock clock;

    @EventListener
    public void onWorkspaceDeleted(WorkspaceDeletedEvent event) {
        int revoked = keys.revokeAllOfWorkspace(event.workspaceId(), clock.instant());
        log.info("Revoked {} API keys of deleted workspace {}", revoked, event.workspaceId());
    }
}
