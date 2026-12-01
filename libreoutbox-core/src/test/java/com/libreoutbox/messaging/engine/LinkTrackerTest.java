// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.common.config.TestProperties;
import com.libreoutbox.common.links.EmailLinkDefaults;
import com.libreoutbox.common.links.EmailLinkTemplates;
import com.libreoutbox.common.links.WorkspaceEmailLinks;
import com.libreoutbox.messaging.config.MessagingProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LinkTrackerTest {
    private static final String TOKEN = "T".repeat(43);

    private final WorkspaceEmailLinks urls =
            new WorkspaceEmailLinks(
                    new EmailLinkDefaults(TestProperties.defaults()), EmailLinkTemplates.NONE);
    private final LinkTracker tracker = tracker(200);

    @Test
    void given_fragmentWithLinks_when_trackClicks_then_httpLinksAreRewrittenByIndex() {
        // GIVEN
        String html =
                "<p>Hi <a href=\"https://example.com/a?x=1&amp;y=2\">A</a>"
                        + " <a href=\" http://example.org/b \">B</a></p>";

        // WHEN
        TrackedHtml tracked = tracker.track(html, urls, TOKEN, true, false);

        // THEN
        assertThat(tracked.links())
                .containsExactly("https://example.com/a?x=1&y=2", "http://example.org/b");
        assertThat(tracked.html())
                .isEqualTo(
                        "<p>Hi <a href=\"http://localhost:3000/api/t/c/"
                                + TOKEN
                                + "/0\">A</a> <a href=\"http://localhost:3000/api/t/c/"
                                + TOKEN
                                + "/1\">B</a></p>");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "mailto:help@example.com",
                "tel:+123",
                "/relative/path",
                "#top",
                "javascript:alert(1)",
                "https://",
                "http://localhost:3000/api/u/abc",
                "http://localhost:3000/api/t/o/abc",
                "https://exa mple.com/",
                ""
            })
    void given_untrackableLink_when_trackClicks_then_leftUnchanged(String href) {
        // GIVEN
        String html = "<a href=\"" + href + "\">x</a>";

        // WHEN
        TrackedHtml tracked = tracker.track(html, urls, TOKEN, true, false);

        // THEN
        assertThat(tracked.links()).isEmpty();
        assertThat(tracked.html()).doesNotContain("/t/c/");
    }

    @Test
    void given_tooLongUrlAndLinkLimit_when_trackClicks_then_onlyAllowedLinksAreTracked() {
        // GIVEN
        LinkTracker limited = tracker(2);
        String html =
                "<a href=\"https://example.com/"
                        + "x".repeat(LinkTracker.MAX_URL_LENGTH)
                        + "\">long</a><a href=\"https://example.com/1\">1</a>"
                        + "<a href=\"https://example.com/2\">2</a>"
                        + "<a href=\"https://example.com/3\">3</a>";

        // WHEN
        TrackedHtml tracked = limited.track(html, urls, TOKEN, true, false);

        // THEN
        assertThat(tracked.links())
                .containsExactly("https://example.com/1", "https://example.com/2");
        assertThat(tracked.html()).contains("href=\"https://example.com/3\"");
    }

    @Test
    void given_fullDocument_when_trackOpens_then_pixelIsAppendedAndDocumentKept() {
        // GIVEN
        String html =
                "<!doctype html><html><head><title>T</title></head><body><p>Hi</p></body></html>";

        // WHEN
        TrackedHtml tracked = tracker.track(html, urls, TOKEN, false, true);

        // THEN
        assertThat(tracked.links()).isEmpty();
        assertThat(tracked.html())
                .startsWith("<!doctype html><html><head><title>T</title></head>")
                .contains(
                        "<p>Hi</p><img src=\"http://localhost:3000/api/t/o/"
                                + TOKEN
                                + "\" width=\"1\" height=\"1\" alt=\"\"")
                .endsWith("</body></html>");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "<!doctype html><html><body><p>Hi</p>",
                "<html><body><p>Hi</p></html>",
                "<p>Hi</p><table><tr><td>unclosed",
                "<html><body><p>Hi</p></body></html><p>after the document</p>"
            })
    void given_missingOrMisplacedClosingTags_when_trackOpens_then_pixelIsStillAdded(String html) {
        // WHEN
        TrackedHtml tracked = tracker.track(html, urls, TOKEN, false, true);

        // THEN
        assertThat(tracked.html()).contains("/api/t/o/" + TOKEN).contains("Hi");
    }

    @Test
    void given_bodyWithoutHtmlTag_when_trackOpens_then_bodyAttributesAndHeadAreKept() {
        // GIVEN
        String html =
                "<head><style>p{color:red}</style></head>"
                        + "<body style=\"background:#eee\"><p>Hi</p></body>";

        // WHEN
        TrackedHtml tracked = tracker.track(html, urls, TOKEN, false, true);

        // THEN
        assertThat(tracked.html())
                .contains("<style>p{color:red}</style></head>")
                .contains("<body style=\"background:#eee\"><p>Hi</p><img src=\"")
                .contains("/api/t/o/" + TOKEN);
    }

    @Test
    void given_noTracking_when_track_then_htmlIsReturnedUnchanged() {
        // GIVEN
        String html = "<P>Unusual   <b>markup";

        // WHEN
        TrackedHtml tracked = tracker.track(html, urls, TOKEN, false, false);

        // THEN
        assertThat(tracked.html()).isSameAs(html);
        assertThat(tracked.links()).isEmpty();
    }

    @Test
    void given_unicodeContent_when_track_then_textIsPreserved() {
        // GIVEN
        String html = "<p>Grüße, 日本 👋</p><a href=\"https://example.com/ü\">ü</a>";

        // WHEN
        TrackedHtml tracked = tracker.track(html, urls, TOKEN, true, true);

        // THEN
        assertThat(tracked.html()).contains("<p>Grüße, 日本 👋</p>");
        assertThat(tracked.links()).containsExactly("https://example.com/%C3%BC");
        assertThat(tracked.toString()).isEqualTo("TrackedHtml[links=1]");
    }

    private LinkTracker tracker(int maxLinks) {
        return new LinkTracker(
                new MessagingProperties(true, true, false, maxLinks, Duration.ofHours(1), 500));
    }
}
