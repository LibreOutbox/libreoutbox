// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** An eligible contact of an audience. */
@Schema(description = "An eligible contact of an audience")
public record AudienceContactResponse(
        UUID id, String email, @Nullable String externalId, Map<String, Object> attributes) {}
