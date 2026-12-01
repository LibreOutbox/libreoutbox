// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api.dto;

import com.libreoutbox.common.security.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** What a pending invitation offers, for the dashboard's accept page. */
@Schema(description = "A pending invitation, as shown to the invited person")
public record InvitationLookupResponse(
        @Schema(example = "Acme") String workspaceName,
        @Schema(
                        description =
                                "The invited email; accepting requires an account with this email",
                        example = "ada@example.com")
                String email,
        Role role,
        Instant expiresAt) {
    /** Omits the email. */
    @Override
    public String toString() {
        return "InvitationLookupResponse[role=" + role + "]";
    }
}
