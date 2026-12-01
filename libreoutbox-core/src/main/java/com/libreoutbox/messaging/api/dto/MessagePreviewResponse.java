// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

/**
 * A sent message rendered again from its pinned template revision and stored render data, without
 * tracking. Never log it.
 */
@Schema(
        description =
                "A sent message rendered again without tracking: no open pixel, original link"
                        + " destinations and an inert unsubscribe link. Show the HTML only in a"
                        + " sandboxed iframe without scripts (sandbox=\"\").")
public record MessagePreviewResponse(
        UUID messageId,
        @Schema(description = "Key of the message's template") String templateKey,
        @Schema(description = "The pinned template revision that was rendered")
                UUID templateRevisionId,
        String subject,
        @Schema(description = "The HTML body (data, never served as a page)") String html,
        @Schema(description = "The plain-text body") String text,
        @Schema(description = "Distinct http(s) links of the HTML body, in document order")
                List<MessagePreviewLinkResponse> links) {

    public MessagePreviewResponse {
        links = List.copyOf(links);
    }

    @Override
    public String toString() {
        return "MessagePreviewResponse[messageId=" + messageId + "]";
    }
}
