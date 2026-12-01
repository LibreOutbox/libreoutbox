// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** A new invitation; {@code acceptUrl} contains the secret token and is shown only once. */
public record CreatedInvitationResponse(
        InvitationResponse invitation,
        @Schema(
                        description =
                                "The dashboard's accept page with the secret token"
                                        + " (<libreoutbox.dashboard-url>/invitations/accept?token=...);"
                                        + " returned only once, share it with the invited person",
                        example = "https://app.example.com/invitations/accept?token=...")
                String acceptUrl) {
    /** Hides the token. */
    @Override
    public String toString() {
        return "CreatedInvitationResponse[invitation=" + invitation + "]";
    }
}
