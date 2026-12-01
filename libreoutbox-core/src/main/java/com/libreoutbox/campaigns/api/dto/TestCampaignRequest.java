// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Sends test copies of a campaign. */
@Schema(description = "Sends test copies of a campaign to up to 10 addresses")
public record TestCampaignRequest(
        @Schema(example = "[\"me@example.com\"]") @NotEmpty @Size(max = 10)
                List<@NotBlank @Email @Size(max = 320) String> emails) {}
