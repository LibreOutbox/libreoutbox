// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.entity;

import com.libreoutbox.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Failed sign-in attempts for one key (a hashed email or a client address) within the current
 * window. Stored in the database so throttling holds across several server instances.
 */
@Getter
@Setter
@Entity
@Table(name = "login_throttles")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoginThrottle extends BaseEntity {
    @Column(name = "throttle_key", nullable = false, updatable = false, length = 100)
    private String throttleKey;

    @Column(nullable = false)
    private int failures;

    @Column(name = "window_started_at", nullable = false)
    private Instant windowStartedAt;

    public LoginThrottle(String throttleKey, Instant windowStartedAt) {
        this.throttleKey = throttleKey;
        this.windowStartedAt = windowStartedAt;
    }
}
