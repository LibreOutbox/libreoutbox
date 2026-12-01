// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.repository;

import com.libreoutbox.identity.entity.UserSession;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Browser sessions, looked up by token hash. */
public interface UserSessionRepository extends JpaRepository<UserSession, UUID> {
    Optional<UserSession> findByTokenHash(String tokenHash);

    List<UserSession> findByUserIdAndRevokedAtIsNull(UUID userId);

    /** Extends the idle window without optimistic locking, so parallel requests never conflict. */
    @Modifying
    @Query(
            "update UserSession s set s.lastSeenAt = :now where s.id = :id and s.lastSeenAt < :threshold")
    int touch(
            @Param("id") UUID id, @Param("now") Instant now, @Param("threshold") Instant threshold);

    @Modifying
    @Query("delete from UserSession s where s.expiresAt < :cutoff or s.revokedAt < :cutoff")
    int deleteExpired(@Param("cutoff") Instant cutoff);
}
