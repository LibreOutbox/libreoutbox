// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * The single installation row (id 1). First-run setup locks it, so two concurrent setup requests
 * cannot both create an owner.
 */
@Getter
@Setter
@Entity
@Table(name = "installation")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Installation {
    public static final int SINGLETON_ID = 1;

    @Id private int id;

    @Column(name = "setup_completed_at")
    private Instant setupCompletedAt;

    /** SHA-256 of the generated setup code; never the code itself. Null once setup is complete. */
    @Column(name = "setup_code_hash", length = 64)
    private String setupCodeHash;
}
