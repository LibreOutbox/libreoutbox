// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.repository;

import com.libreoutbox.oauth.entity.OAuthRefreshToken;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Refresh tokens, looked up by hash. */
public interface OAuthRefreshTokenRepository extends JpaRepository<OAuthRefreshToken, UUID> {
    Optional<OAuthRefreshToken> findByTokenHash(String tokenHash);

    /** Locks the token so concurrent refreshes rotate it exactly once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from OAuthRefreshToken t where t.tokenHash = :tokenHash")
    Optional<OAuthRefreshToken> findLockedByTokenHash(@Param("tokenHash") String tokenHash);

    @Modifying
    @Query("delete from OAuthRefreshToken t where t.grantId = :grantId")
    int deleteByGrantId(@Param("grantId") UUID grantId);

    @Modifying
    @Query("delete from OAuthRefreshToken t where t.grantId in :grantIds")
    int deleteByGrantIds(@Param("grantIds") Collection<UUID> grantIds);

    /** Expired tokens, and used ones older than the cutoff (kept a while for reuse detection). */
    @Modifying
    @Query(
            "delete from OAuthRefreshToken t where t.expiresAt < :now"
                    + " or (t.usedAt is not null and t.usedAt < :usedCutoff)")
    int deleteStale(@Param("now") Instant now, @Param("usedCutoff") Instant usedCutoff);
}
