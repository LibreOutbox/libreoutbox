// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.repository;

import com.libreoutbox.oauth.entity.OAuthAuthorizationRequest;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Authorization requests, addressed by the hash of their handle or code. */
public interface OAuthAuthorizationRequestRepository
        extends JpaRepository<OAuthAuthorizationRequest, UUID> {
    Optional<OAuthAuthorizationRequest> findByHandleHash(String handleHash);

    /** Locks the request so a code is redeemed at most once, also across nodes. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from OAuthAuthorizationRequest r where r.codeHash = :codeHash")
    Optional<OAuthAuthorizationRequest> findLockedByCodeHash(@Param("codeHash") String codeHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from OAuthAuthorizationRequest r where r.handleHash = :handleHash")
    Optional<OAuthAuthorizationRequest> findLockedByHandleHash(
            @Param("handleHash") String handleHash);

    @Modifying
    @Query("delete from OAuthAuthorizationRequest r where r.expiresAt < :cutoff")
    int deleteExpired(@Param("cutoff") Instant cutoff);
}
