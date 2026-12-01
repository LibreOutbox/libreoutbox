// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api.dto;

import com.libreoutbox.messaging.api.dto.MessagePreviewLinkResponse;
import com.libreoutbox.messaging.api.dto.MessagePreviewResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A sent email for an assistant: subject, plain text and links, without the HTML (large and only
 * useful in a sandboxed frame) and without links that may carry a one-time or personal token, so a
 * preview can never hand an assistant a working password reset or sign-in link.
 *
 * @param messageId the message
 * @param templateKey the key of the message's template
 * @param templateRevisionId the template revision that was rendered
 * @param subject the subject
 * @param text the plain-text body; possibly one-time links are replaced by {@link #REMOVED_LINK}
 * @param links the distinct links of the HTML body in document order; possibly one-time links have
 *     no URL
 */
public record EmailPreviewResponse(
        UUID messageId,
        String templateKey,
        UUID templateRevisionId,
        String subject,
        String text,
        List<Link> links) {
    public static final String REMOVED_LINK = "[link removed: it may be one-time or personal]";

    public static EmailPreviewResponse of(MessagePreviewResponse preview) {
        String text = preview.text() == null ? "" : preview.text();

        for (MessagePreviewLinkResponse link : preview.links()) {
            if (link.possiblyOneTime() && !link.url().isEmpty()) {
                text = text.replace(link.url(), REMOVED_LINK);
            }
        }

        return new EmailPreviewResponse(
                preview.messageId(),
                preview.templateKey(),
                preview.templateRevisionId(),
                preview.subject(),
                text,
                preview.links().stream()
                        .map(link ->
                                new Link(
                                        link.possiblyOneTime() ? null : link.url(),
                                        link.possiblyOneTime()))
                        .toList());
    }

    /**
     * A link of the email.
     *
     * @param url the destination, absent when the link may carry a one-time or personal token
     * @param possiblyOneTime whether the link looks like a reset, sign-in or confirmation link
     */
    public record Link(
            @Schema(description = "The destination; absent for possibly one-time links")
                    @Nullable String url,
            boolean possiblyOneTime) {}
}
