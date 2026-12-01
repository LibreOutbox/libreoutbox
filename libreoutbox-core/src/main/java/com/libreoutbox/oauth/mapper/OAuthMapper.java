// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.mapper;

import com.libreoutbox.common.directory.UserDirectory.UserSummary;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.oauth.api.dto.OAuthClientSummaryResponse;
import com.libreoutbox.oauth.api.dto.OAuthGrantResponse;
import com.libreoutbox.oauth.api.dto.OAuthGrantUserResponse;
import com.libreoutbox.oauth.api.dto.OAuthGrantWorkspaceResponse;
import com.libreoutbox.oauth.api.dto.OAuthScopeGroupResponse;
import com.libreoutbox.oauth.api.dto.OAuthScopeResponse;
import com.libreoutbox.oauth.entity.OAuthClient;
import com.libreoutbox.oauth.entity.OAuthGrant;
import com.libreoutbox.oauth.model.OAuthScopes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Maps OAuth entities to API responses. */
public final class OAuthMapper {
    private OAuthMapper() {}

    public static OAuthClientSummaryResponse toSummary(OAuthClient client) {
        return new OAuthClientSummaryResponse(
                client.getId(),
                client.getClientId(),
                client.getClientName(),
                client.getClientUri(),
                client.getLogoUri());
    }

    public static OAuthGrantResponse toGrant(
            OAuthGrant grant,
            OAuthClient client,
            UserSummary user,
            List<OAuthGrantWorkspaceResponse> workspaces) {
        return new OAuthGrantResponse(
                grant.getId(),
                client == null ? null : toSummary(client),
                user == null
                        ? new OAuthGrantUserResponse(grant.getUserId(), null, null)
                        : new OAuthGrantUserResponse(user.id(), user.email(), user.displayName()),
                workspaces,
                scopes(grant.getScopes()),
                grant.getCreatedAt(),
                grant.getLastUsedAt(),
                grant.getExpiresAt());
    }

    /** The scopes grouped by area, in catalog order. */
    public static List<OAuthScopeGroupResponse> toScopeGroups(Set<Permission> scopes) {
        Map<String, List<OAuthScopeResponse>> groups = new LinkedHashMap<>();
        scopes.stream()
                .sorted()
                .forEach(p ->
                        groups.computeIfAbsent(OAuthScopes.area(p), key -> new ArrayList<>())
                                .add(new OAuthScopeResponse(p.value(), OAuthScopes.describe(p))));

        return groups.entrySet().stream()
                .map(e ->
                        new OAuthScopeGroupResponse(
                                e.getKey(), OAuthScopes.areaLabel(e.getKey()), e.getValue()))
                .toList();
    }

    public static List<String> scopes(String scopes) {
        return Arrays.stream(scopes.split(" ", -1)).filter(s -> !s.isBlank()).toList();
    }
}
