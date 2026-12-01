// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.mapper;

import com.libreoutbox.contacts.api.dto.SuppressionResponse;
import com.libreoutbox.contacts.entity.Suppression;

/** Maps suppressions to API responses. */
public final class SuppressionMapper {
    private SuppressionMapper() {}

    public static SuppressionResponse toResponse(Suppression suppression) {
        return new SuppressionResponse(
                suppression.getId(),
                suppression.getEmail(),
                suppression.getReason(),
                suppression.getSoftBounceCount(),
                suppression.getSuppressedAt(),
                suppression.getCreatedAt(),
                suppression.getUpdatedAt());
    }
}
