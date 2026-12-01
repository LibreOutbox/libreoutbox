// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.engine;

import com.libreoutbox.common.links.WorkspaceEmailLinks;
import com.libreoutbox.messaging.config.MessagingProperties;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Component;

/**
 * Adds click and open tracking to rendered HTML with jsoup.
 *
 * <ul>
 *   <li>Clicks: the {@code href} of each absolute {@code http(s)} link is replaced with the
 *       workspace's click redirect ({@link WorkspaceEmailLinks#click}); the original URL is
 *       returned by index and stored with the message, so the redirect only ever goes to URLs the
 *       email contained. LibreOutbox's own links (unsubscribe and tracking links, including the
 *       workspace's link templates), {@code mailto:} and other schemes, unparsable and overly long
 *       URLs stay unchanged.
 *   <li>Opens: a 1x1 image pointing to the workspace's open pixel ({@link
 *       WorkspaceEmailLinks#open}) is appended to the body. The HTML is parsed, so a missing or
 *       misplaced {@code </body>} or {@code </html>} does not matter.
 * </ul>
 *
 * <p>Fragments stay fragments and full documents stay full documents; the output is not
 * pretty-printed so the email layout does not change.
 */
@Component
public class LinkTracker {
    /** Longest URL that is tracked; keeps the stored link list bounded. */
    public static final int MAX_URL_LENGTH = 2000;

    /**
     * A document rather than a body fragment: a doctype or an {@code html}, {@code head} or {@code
     * body} tag. Documents with a {@code body} but no {@code html} tag must be parsed as documents
     * too, otherwise the body's attributes (background, styles) and the head would be dropped.
     */
    private static final Pattern FULL_DOCUMENT =
            Pattern.compile("(?i)<(!doctype|html|head|body)[\\s>]");

    private final int maxLinks;

    public LinkTracker(MessagingProperties properties) {
        this.maxLinks = properties.maxTrackedLinks();
    }

    /** Tracks the HTML of one message with its tracking token and its workspace's links. */
    public TrackedHtml track(
            String html, WorkspaceEmailLinks urls, String token, boolean clicks, boolean opens) {
        if (!clicks && !opens) {
            return new TrackedHtml(html, List.of());
        }

        boolean fullDocument = FULL_DOCUMENT.matcher(html).find();
        Document document = fullDocument ? Jsoup.parse(html) : Jsoup.parseBodyFragment(html);
        document.outputSettings().prettyPrint(false);
        List<String> links = clicks ? rewriteLinks(document, urls, token) : List.of();

        if (opens) {
            appendPixel(document, urls, token);
        }

        String output = fullDocument ? document.outerHtml() : document.body().html();

        return new TrackedHtml(output, links);
    }

    private List<String> rewriteLinks(Document document, WorkspaceEmailLinks urls, String token) {
        List<String> links = new ArrayList<>();

        for (Element anchor : document.select("a[href]")) {
            if (links.size() >= maxLinks) {
                break;
            }

            Optional<String> target = trackableTarget(anchor.attr("href").trim(), urls);

            if (target.isPresent()) {
                anchor.attr("href", urls.click(token, links.size()));
                links.add(target.get());
            }
        }

        return links;
    }

    /**
     * The redirect target of a trackable link: the URL in its ASCII form (non-ASCII characters
     * percent-encoded), which is safe to send in a {@code Location} header.
     */
    private static Optional<String> trackableTarget(String href, WorkspaceEmailLinks urls) {
        if (href.isEmpty() || href.length() > MAX_URL_LENGTH || urls.isOwn(href)) {
            return Optional.empty();
        }

        try {
            URI uri = new URI(href);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            boolean web =
                    (scheme.equals("http") || scheme.equals("https")) && uri.getHost() != null;
            String ascii = uri.toASCIIString();

            return web && ascii.length() <= MAX_URL_LENGTH ? Optional.of(ascii) : Optional.empty();
        } catch (URISyntaxException exception) {
            return Optional.empty();
        }
    }

    private static void appendPixel(Document document, WorkspaceEmailLinks urls, String token) {
        document.body()
                .appendElement("img")
                .attr("src", urls.open(token))
                .attr("width", "1")
                .attr("height", "1")
                .attr("alt", "")
                .attr("style", "border:0;width:1px;height:1px");
    }
}
