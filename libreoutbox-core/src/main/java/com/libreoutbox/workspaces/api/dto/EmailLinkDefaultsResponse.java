// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** The default links, used for every link template the workspace does not set. */
@Schema(
        description =
                "Read-only: the links used where the workspace sets no template, LibreOutbox's own"
                        + " endpoints below its public URL, with the same placeholders.")
public record EmailLinkDefaultsResponse(
        @Schema(example = "https://api.example.com/api/u/{token}") String oneClickUnsubscribeUrl,
        @Schema(example = "https://api.example.com/api/u/{token}") String unsubscribeUrl,
        @Schema(example = "https://api.example.com/api/t/o/{token}") String openTrackingUrl,
        @Schema(example = "https://api.example.com/api/t/c/{token}/{index}")
                String clickTrackingUrl,
        @Schema(example = "https://api.example.com/api/v1/provider-feedback/{token}")
                String providerFeedbackUrl) {}
