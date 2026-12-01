// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** The user's decision on the consent screen. */
public record AuthorizationDecisionRequest(
        @Schema(description = "true to allow, false to deny") @NotNull Boolean approve,
        @Schema(
                        description =
                                "Workspaces the connection may use; at least one, each one the"
                                        + " user belongs to. Required when approving. Consenting"
                                        + " again replaces the workspaces of the existing"
                                        + " connection")
                @Size(max = 100)
                List<@NotNull UUID> workspaceIds,
        @Schema(
                        description =
                                "Scopes to grant; a non-empty subset of the requested scopes that"
                                        + " the user's role allows in at least one chosen"
                                        + " workspace. Required when approving",
                        example = "[\"contacts:read\", \"campaigns:read\"]")
                @Size(max = 50)
                List<@NotBlank @Size(max = 50) String> scopes) {}
