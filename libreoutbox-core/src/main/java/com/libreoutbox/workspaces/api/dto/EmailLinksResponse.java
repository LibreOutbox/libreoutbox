// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** The workspace's email link templates; null means the default link. */
@Schema(
        description =
                "URL templates of the links LibreOutbox generates for this workspace. Null (or"
                        + " missing) means the default link (linkDefaults). The real endpoints do"
                        + " not change: a template points at a host the workspace controls, which"
                        + " forwards the request to the matching LibreOutbox endpoint. LibreOutbox"
                        + " does not verify that the workspace owns the template's domain.")
public record EmailLinksResponse(
        @Schema(
                        example = "https://links.example.com/one-click-unsubscribe?token={token}",
                        description =
                                "List-Unsubscribe URL that mail clients POST to (RFC 8058);"
                                        + " forward to POST /api/u/{token}; null for the default")
                @Nullable String oneClickUnsubscribeUrl,
        @Schema(
                        example = "https://links.example.com/unsubscribe?token={token}",
                        description =
                                "Unsubscribe link of the email body ({{unsubscribeUrl}}); forward"
                                        + " to GET and POST /api/u/{token}; null falls back to"
                                        + " oneClickUnsubscribeUrl, then the default")
                @Nullable String unsubscribeUrl,
        @Schema(
                        example = "https://links.example.com/o/{token}",
                        description =
                                "Open tracking pixel; forward to GET /api/t/o/{token}; null for"
                                        + " the default")
                @Nullable String openTrackingUrl,
        @Schema(
                        example = "https://links.example.com/c/{token}/{index}",
                        description =
                                "Click redirect; forward to GET /api/t/c/{token}/{index}; null for"
                                        + " the default")
                @Nullable String clickTrackingUrl,
        @Schema(
                        example = "https://links.example.com/provider-feedback/{token}",
                        description =
                                "Provider delivery feedback webhook; forward to POST"
                                        + " /api/v1/provider-feedback/{token}; null for the"
                                        + " default")
                @Nullable String providerFeedbackUrl) {}
