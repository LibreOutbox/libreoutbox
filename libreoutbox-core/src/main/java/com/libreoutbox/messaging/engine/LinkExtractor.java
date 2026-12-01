// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.engine;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

/** Lists the distinct absolute {@code http(s)} links of rendered HTML, in document order. */
public final class LinkExtractor {
    private LinkExtractor() {}

    /** At most {@code max} distinct links no longer than {@link LinkTracker#MAX_URL_LENGTH}. */
    public static List<String> links(String html, int max) {
        Set<String> links = new LinkedHashSet<>();

        for (Element anchor : Jsoup.parse(html).select("a[href]")) {
            if (links.size() >= max) {
                break;
            }

            String href = anchor.attr("href").trim();

            if (isWebLink(href)) {
                links.add(href);
            }
        }

        return List.copyOf(links);
    }

    private static boolean isWebLink(String href) {
        if (href.isEmpty() || href.length() > LinkTracker.MAX_URL_LENGTH) {
            return false;
        }

        try {
            URI uri = new URI(href);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);

            return (scheme.equals("http") || scheme.equals("https")) && uri.getHost() != null;
        } catch (URISyntaxException exception) {
            return false;
        }
    }
}
