// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.messaging.api.dto.MessagePreviewLinkResponse;
import com.libreoutbox.messaging.api.dto.MessagePreviewResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EmailPreviewResponseTest {

    @Test
    void given_previewWithOneTimeLink_when_converted_then_linkIsRemovedFromTextAndLinks() {
        // GIVEN
        MessagePreviewResponse preview =
                new MessagePreviewResponse(
                        UUID.randomUUID(),
                        "reset",
                        UUID.randomUUID(),
                        "Reset your password",
                        "<p>secret html</p>",
                        "Reset: https://example.com/reset?token=abc\nDocs: https://example.com/docs",
                        List.of(
                                new MessagePreviewLinkResponse(
                                        "https://example.com/reset?token=abc", true),
                                new MessagePreviewLinkResponse("https://example.com/docs", false)));

        // WHEN
        EmailPreviewResponse response = EmailPreviewResponse.of(preview);

        // THEN
        assertThat(response.text())
                .doesNotContain("token=abc")
                .contains(EmailPreviewResponse.REMOVED_LINK)
                .contains("https://example.com/docs");
        assertThat(response.links())
                .containsExactly(
                        new EmailPreviewResponse.Link(null, true),
                        new EmailPreviewResponse.Link("https://example.com/docs", false));
        assertThat(response.toString()).doesNotContain("secret html");
    }

    @Test
    void given_previewWithoutText_when_converted_then_textIsEmpty() {
        // GIVEN
        MessagePreviewResponse preview =
                new MessagePreviewResponse(
                        UUID.randomUUID(),
                        "t",
                        UUID.randomUUID(),
                        "s",
                        "<p>x</p>",
                        null,
                        List.of());

        // WHEN
        EmailPreviewResponse response = EmailPreviewResponse.of(preview);

        // THEN
        assertThat(response.text()).isEmpty();
        assertThat(response.links()).isEmpty();
    }
}
