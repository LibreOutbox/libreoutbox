// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.repository;

import com.libreoutbox.identity.entity.LoginThrottle;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Failed sign-in counters. */
public interface LoginThrottleRepository extends JpaRepository<LoginThrottle, UUID> {
    Optional<LoginThrottle> findByThrottleKey(String throttleKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from LoginThrottle t where t.throttleKey = :key")
    Optional<LoginThrottle> lockByThrottleKey(@Param("key") String key);

    @Modifying
    @Query("delete from LoginThrottle t where t.windowStartedAt < :cutoff")
    int deleteStale(@Param("cutoff") Instant cutoff);
}
