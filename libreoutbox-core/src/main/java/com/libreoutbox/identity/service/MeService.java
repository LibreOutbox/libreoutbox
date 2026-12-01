// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import com.libreoutbox.identity.api.dto.MeResponse;
import com.libreoutbox.workspaces.service.WorkspaceService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Assembles the signed-in user's profile and workspace list. */
@Service
@RequiredArgsConstructor
public class MeService {
    private final UserService users;
    private final WorkspaceService workspaces;

    @Transactional(readOnly = true)
    public MeResponse of(UUID userId) {
        return new MeResponse(
                UserService.toResponse(users.require(userId)), workspaces.listForUser(userId));
    }
}
