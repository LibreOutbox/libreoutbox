// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.repository;

import com.libreoutbox.oauth.entity.OAuthAccessToken;
import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Access tokens, looked up by hash (unique index) on every MCP request. */
public interface OAuthAccessTokenRepository extends JpaRepository<OAuthAccessToken, UUID> {
    Optional<OAuthAccessToken> findByTokenHash(String tokenHash);

    @Modifying
    @Query("delete from OAuthAccessToken t where t.grantId = :grantId")
    int deleteByGrantId(@Param("grantId") UUID grantId);

    @Modifying
    @Query("delete from OAuthAccessToken t where t.grantId in :grantIds")
    int deleteByGrantIds(@Param("grantIds") Collection<UUID> grantIds);

    @Modifying
    @Query("delete from OAuthAccessToken t where t.expiresAt < :now")
    int deleteExpired(@Param("now") Instant now);
}
