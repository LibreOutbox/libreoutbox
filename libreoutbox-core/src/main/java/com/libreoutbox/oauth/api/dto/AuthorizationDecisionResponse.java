// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Where the dashboard sends the browser after the decision (the client's redirect URI). */
public record AuthorizationDecisionResponse(
        @Schema(
                        description =
                                "The client's redirect URI with code (or error), state and iss;"
                                        + " navigate to it")
                String redirectUri) {
    @Override
    public String toString() {
        return "AuthorizationDecisionResponse[redirect]";
    }
}
