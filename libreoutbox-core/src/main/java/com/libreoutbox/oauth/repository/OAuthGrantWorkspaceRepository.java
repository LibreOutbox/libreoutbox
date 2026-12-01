// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.repository;

import com.libreoutbox.oauth.entity.OAuthGrantWorkspace;
import com.libreoutbox.oauth.entity.OAuthGrantWorkspaceKey;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Workspaces of grants. Lookups by grant use the primary key; lookups by workspace use {@code
 * ix_oauth_grant_workspaces_workspace}.
 */
public interface OAuthGrantWorkspaceRepository
        extends JpaRepository<OAuthGrantWorkspace, OAuthGrantWorkspaceKey> {
    @Query("select w.key.workspaceId from OAuthGrantWorkspace w where w.key.grantId = :grantId")
    List<UUID> findWorkspaceIds(@Param("grantId") UUID grantId);

    @Query("select w from OAuthGrantWorkspace w where w.key.grantId in :grantIds")
    List<OAuthGrantWorkspace> findByGrantIds(@Param("grantIds") Collection<UUID> grantIds);

    @Modifying
    @Query(
            "delete from OAuthGrantWorkspace w where w.key.grantId = :grantId"
                    + " and w.key.workspaceId in :workspaceIds")
    int deleteWorkspaces(
            @Param("grantId") UUID grantId, @Param("workspaceIds") Collection<UUID> workspaceIds);

    /** Removes one workspace from several grants in one statement. */
    @Modifying
    @Query(
            "delete from OAuthGrantWorkspace w where w.key.workspaceId = :workspaceId"
                    + " and w.key.grantId in :grantIds")
    int deleteWorkspaceOfGrants(
            @Param("workspaceId") UUID workspaceId, @Param("grantIds") Collection<UUID> grantIds);
}
