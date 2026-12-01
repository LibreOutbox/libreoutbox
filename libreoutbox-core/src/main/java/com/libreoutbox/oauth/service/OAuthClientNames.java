// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.service;

import com.libreoutbox.common.directory.OAuthClientDirectory;
import com.libreoutbox.oauth.entity.OAuthClient;
import com.libreoutbox.oauth.entity.OAuthGrant;
import com.libreoutbox.oauth.entity.OAuthGrantWorkspaceKey;
import com.libreoutbox.oauth.repository.OAuthClientRepository;
import com.libreoutbox.oauth.repository.OAuthGrantRepository;
import com.libreoutbox.oauth.repository.OAuthGrantWorkspaceRepository;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Names the client of a grant for the audit log ("user via Claude"). Only grants that may use the
 * workspace are answered, so one tenant's audit entry never names another tenant's connection. The
 * name comes from the client's metadata document and is not verified.
 */
@Service
@RequiredArgsConstructor
public class OAuthClientNames implements OAuthClientDirectory {
    private final OAuthGrantRepository grants;
    private final OAuthGrantWorkspaceRepository grantWorkspaces;
    private final OAuthClientRepository clients;

    @Override
    @Transactional(readOnly = true)
    public Optional<String> clientName(UUID workspaceId, UUID grantId) {
        if (workspaceId == null
                || grantId == null
                || !grantWorkspaces.existsById(new OAuthGrantWorkspaceKey(grantId, workspaceId))) {
            return Optional.empty();
        }

        return grants.findById(grantId)
                .map(OAuthGrant::getClientId)
                .flatMap(clients::findById)
                .map(OAuthClient::getClientName);
    }
}
