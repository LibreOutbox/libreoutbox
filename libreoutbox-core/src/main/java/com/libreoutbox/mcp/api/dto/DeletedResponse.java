// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api.dto;

import java.util.UUID;

/** Result of a delete or erase tool: tools always return JSON objects. */
public record DeletedResponse(UUID id, boolean deleted) {
    public static DeletedResponse of(UUID id) {
        return new DeletedResponse(id, true);
    }
}
