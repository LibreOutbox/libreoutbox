// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** A link of a previewed message, as the recipient received it before click tracking. */
@Schema(description = "An original link of a previewed message")
public record MessagePreviewLinkResponse(
        @Schema(description = "The destination URL (not the tracked redirect)") String url,
        @Schema(
                        description =
                                "Whether the URL looks like it carries a one-time or personal token"
                                        + " (reset, sign-in, signed or confirmation links): warn"
                                        + " before opening it, since that could consume the token or"
                                        + " act as the recipient")
                boolean possiblyOneTime) {}
