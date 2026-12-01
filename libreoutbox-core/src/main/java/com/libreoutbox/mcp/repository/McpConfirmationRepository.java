// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.repository;

import com.libreoutbox.mcp.entity.McpConfirmation;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Prepared confirmations, scoped to their workspace. */
public interface McpConfirmationRepository extends JpaRepository<McpConfirmation, UUID> {
    /** Locks the confirmation so a token is used at most once, also across nodes. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select c from McpConfirmation c where c.tokenHash = :tokenHash"
                    + " and c.workspaceId = :workspaceId")
    Optional<McpConfirmation> findLocked(
            @Param("tokenHash") String tokenHash, @Param("workspaceId") UUID workspaceId);

    @Modifying
    @Query("delete from McpConfirmation c where c.expiresAt < :cutoff")
    int deleteExpired(@Param("cutoff") Instant cutoff);
}
