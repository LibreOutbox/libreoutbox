// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Accepts an invitation as the signed-in user. */
public record AcceptInvitationRequest(@NotBlank @Size(max = 128) String token) {
    @Override
    public String toString() {
        return "AcceptInvitationRequest[]";
    }
}
