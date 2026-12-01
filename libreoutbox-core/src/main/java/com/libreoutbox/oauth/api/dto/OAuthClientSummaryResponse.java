// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * An OAuth client as shown on the consent screen and in the dashboard. Name, home page and logo
 * come from the client's metadata document and are not verified.
 */
public record OAuthClientSummaryResponse(
        UUID id,
        @Schema(
                        description =
                                "The OAuth client_id: the HTTPS URL of its client ID metadata document")
                String clientId,
        @Schema(description = "Name chosen by the client; not verified", example = "Claude")
                String name,
        @Schema(
                        description =
                                "Home page chosen by the client (client_uri): an HTTPS URL, not"
                                        + " verified; show it as a link")
                @Nullable String clientUri,
        @Schema(
                        description =
                                "Logo chosen by the client (logo_uri): an HTTPS URL, not verified"
                                        + " and never fetched by the server; render it only as an"
                                        + " image")
                @Nullable String logoUri) {}
