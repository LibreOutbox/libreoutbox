// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.links;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.common.config.TestProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WorkspaceEmailLinksTest {
    private static final String TOKEN = "T".repeat(43);
    private static final EmailLinkDefaults DEFAULTS =
            new EmailLinkDefaults(TestProperties.defaults());
    private static final EmailLinkTemplates ALL =
            new EmailLinkTemplates(
                    "https://api.example1.com/one-click-unsubscribe?token={token}",
                    "https://links.example1.com/unsubscribe/{token}",
                    "https://links.example1.com/o/{token}.gif",
                    "https://links.example1.com/c/{token}/{index}",
                    "https://api.example1.com/feedback/{token}");

    @Test
    void given_noTemplates_when_buildingLinks_then_defaultsBelowThePublicUrl() {
        // GIVEN
        WorkspaceEmailLinks links = new WorkspaceEmailLinks(DEFAULTS, EmailLinkTemplates.NONE);

        // WHEN
        // THEN
        assertThat(links.unsubscribe(TOKEN)).isEqualTo("http://localhost:3000/api/u/" + TOKEN);
        assertThat(links.oneClickUnsubscribe(TOKEN))
                .isEqualTo("http://localhost:3000/api/u/" + TOKEN);
        assertThat(links.previewUnsubscribe()).isEqualTo("http://localhost:3000/api/u/preview");
        assertThat(links.open(TOKEN)).isEqualTo("http://localhost:3000/api/t/o/" + TOKEN);
        assertThat(links.click(TOKEN, 3))
                .isEqualTo("http://localhost:3000/api/t/c/" + TOKEN + "/3");
        assertThat(links.providerFeedback(TOKEN))
                .isEqualTo("http://localhost:3000/api/v1/provider-feedback/" + TOKEN);
    }

    @Test
    void given_allTemplates_when_buildingLinks_then_eachLinkUsesItsTemplate() {
        // GIVEN
        WorkspaceEmailLinks links = new WorkspaceEmailLinks(DEFAULTS, ALL);

        // WHEN
        // THEN
        assertThat(links.oneClickUnsubscribe(TOKEN))
                .isEqualTo("https://api.example1.com/one-click-unsubscribe?token=" + TOKEN);
        assertThat(links.unsubscribe(TOKEN))
                .isEqualTo("https://links.example1.com/unsubscribe/" + TOKEN);
        assertThat(links.previewUnsubscribe())
                .isEqualTo("https://links.example1.com/unsubscribe/preview");
        assertThat(links.open(TOKEN)).isEqualTo("https://links.example1.com/o/" + TOKEN + ".gif");
        assertThat(links.click(TOKEN, 0)).isEqualTo("https://links.example1.com/c/" + TOKEN + "/0");
        assertThat(links.providerFeedback(TOKEN))
                .isEqualTo("https://api.example1.com/feedback/" + TOKEN);
    }

    @Test
    void given_onlyOneClickTemplate_when_unsubscribe_then_bodyLinkFallsBackToOneClick() {
        // GIVEN
        WorkspaceEmailLinks links =
                new WorkspaceEmailLinks(
                        DEFAULTS,
                        new EmailLinkTemplates(
                                "https://api.example2.com/u?token={token}",
                                null,
                                null,
                                null,
                                null));

        // WHEN
        String body = links.unsubscribe(TOKEN);
        String header = links.oneClickUnsubscribe(TOKEN);

        // THEN
        assertThat(body).isEqualTo("https://api.example2.com/u?token=" + TOKEN);
        assertThat(header).isEqualTo(body);
        assertThat(links.previewUnsubscribe())
                .isEqualTo("https://api.example2.com/u?token=preview");
        assertThat(links.open(TOKEN)).isEqualTo("http://localhost:3000/api/t/o/" + TOKEN);
    }

    @Test
    void given_onlyBodyTemplate_when_oneClickUnsubscribe_then_headerKeepsTheDefault() {
        // GIVEN
        WorkspaceEmailLinks links =
                new WorkspaceEmailLinks(
                        DEFAULTS,
                        new EmailLinkTemplates(
                                null, "https://links.example.com/u/{token}", null, null, null));

        // WHEN
        String body = links.unsubscribe(TOKEN);
        String header = links.oneClickUnsubscribe(TOKEN);

        // THEN
        assertThat(body).isEqualTo("https://links.example.com/u/" + TOKEN);
        assertThat(header).isEqualTo("http://localhost:3000/api/u/" + TOKEN);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://localhost:3000/api/u/abc",
                "http://localhost:3000/api/t/o/abc",
                "https://api.example1.com/one-click-unsubscribe?token=abc",
                "https://links.example1.com/unsubscribe/preview",
                "https://links.example1.com/o/abc.gif",
                "https://links.example1.com/c/abc/7"
            })
    void given_ownLink_when_isOwn_then_true(String url) {
        // GIVEN
        WorkspaceEmailLinks links = new WorkspaceEmailLinks(DEFAULTS, ALL);

        // WHEN
        boolean own = links.isOwn(url);

        // THEN
        assertThat(own).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://links.example1.com/",
                "https://links.example1.com/unsubscribe/",
                "https://links.example1.com/offer",
                "https://example.com/api/u/abc"
            })
    void given_foreignLink_when_isOwn_then_false(String url) {
        // GIVEN
        WorkspaceEmailLinks links = new WorkspaceEmailLinks(DEFAULTS, ALL);

        // WHEN
        boolean own = links.isOwn(url);

        // THEN
        assertThat(own).isFalse();
    }
}
