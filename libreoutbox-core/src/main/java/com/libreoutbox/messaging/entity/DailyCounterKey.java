// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.UUID;

/** Workspace and UTC day of a daily counter row. */
@Embeddable
public record DailyCounterKey(
        @Column(name = "workspace_id") UUID workspaceId, @Column(name = "stat_date") LocalDate day)
        implements Serializable {}
