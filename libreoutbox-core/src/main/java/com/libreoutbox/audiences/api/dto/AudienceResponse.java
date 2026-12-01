// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** An audience. */
@Schema(description = "An audience")
public record AudienceResponse(
        UUID id,
        String key,
        String name,
        @Nullable String description,
        Map<String, Object> definition,
        @Nullable Instant archivedAt,
        Instant createdAt,
        Instant updatedAt) {}
