// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.repository;

import com.libreoutbox.identity.entity.Installation;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

/** The installation singleton. */
public interface InstallationRepository extends JpaRepository<Installation, Integer> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Installation i where i.id = 1")
    Optional<Installation> lockSingleton();
}
