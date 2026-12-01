// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audit.api.dto;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** An audit event. */
public record AuditEventResponse(
        UUID id,
        AuditActorResponse actor,
        String action,
        @Nullable String targetType,
        @Nullable String targetId,
        Instant createdAt) {}
