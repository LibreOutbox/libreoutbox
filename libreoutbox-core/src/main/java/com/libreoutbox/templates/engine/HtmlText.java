// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.NodeTraversor;
import org.jsoup.select.NodeVisitor;

/** HTML helpers for emails: plain-text alternatives and hidden preheaders. */
public final class HtmlText {
    private static final Pattern BODY_TAG =
            Pattern.compile("<body\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern BLANK_LINES = Pattern.compile("\n{3,}");
    private static final Pattern TRAILING_SPACES = Pattern.compile("[ \\t]+\n");

    /** Elements that start on a new line. */
    private static final Set<String> BLOCKS =
            Set.of(
                    "p",
                    "div",
                    "h1",
                    "h2",
                    "h3",
                    "h4",
                    "h5",
                    "h6",
                    "table",
                    "tr",
                    "ul",
                    "ol",
                    "blockquote",
                    "section",
                    "article",
                    "header",
                    "footer",
                    "hr",
                    "pre",
                    "li");

    /** Blocks followed by a blank line, like paragraphs. */
    private static final Set<String> PARAGRAPHS =
            Set.of(
                    "p",
                    "h1",
                    "h2",
                    "h3",
                    "h4",
                    "h5",
                    "h6",
                    "table",
                    "ul",
                    "ol",
                    "blockquote",
                    "pre",
                    "hr");

    /** Hides the preview text in every major client while keeping it first in the body. */
    private static final String PREHEADER_STYLE =
            "display:none!important;visibility:hidden;mso-hide:all;font-size:1px;line-height:1px;"
                    + "max-height:0;max-width:0;opacity:0;overflow:hidden;color:transparent";

    private HtmlText() {}

    /** A readable plain-text version of an HTML email, with links as "text (url)". */
    public static String toText(String html) {
        Document document = Jsoup.parse(html);
        document.select("head, script, style, title, template").remove();
        StringBuilder text = new StringBuilder();
        NodeTraversor.traverse(new TextVisitor(text), document.body());
        String normalized = TRAILING_SPACES.matcher(text.toString()).replaceAll("\n");

        return BLANK_LINES.matcher(normalized).replaceAll("\n\n").strip();
    }

    /** Inserts the escaped preheader as a hidden span right after the opening body tag. */
    public static String injectPreheader(String html, String preheader) {
        String span =
                "<span style=\"" + PREHEADER_STYLE + "\">" + Entities.escape(preheader) + "</span>";
        Matcher body = BODY_TAG.matcher(html);

        if (body.find()) {
            return html.substring(0, body.end()) + span + html.substring(body.end());
        }

        return span + html;
    }

    private static final class TextVisitor implements NodeVisitor {
        private final StringBuilder text;

        TextVisitor(StringBuilder text) {
            this.text = text;
        }

        @Override
        public void head(Node node, int depth) {
            if (node instanceof TextNode textNode) {
                appendWords(textNode.text());
            } else if (node instanceof Element element) {
                String tag = element.normalName();

                if ("br".equals(tag)) {
                    text.append('\n');
                } else if (BLOCKS.contains(tag)) {
                    newLine();
                }

                if ("li".equals(tag)) {
                    text.append("- ");
                }
            }
        }

        @Override
        public void tail(Node node, int depth) {
            if (!(node instanceof Element element)) {
                return;
            }

            String tag = element.normalName();

            if ("a".equals(tag)) {
                appendLink(element);
            } else if ("td".equals(tag) || "th".equals(tag)) {
                text.append(' ');
            } else if (PARAGRAPHS.contains(tag)) {
                text.append("\n\n");
            } else if (BLOCKS.contains(tag)) {
                text.append('\n');
            }
        }

        private void appendWords(String words) {
            String collapsed = words.replaceAll("\\s+", " ");

            if (collapsed.isBlank()) {
                if (!text.isEmpty()
                        && text.charAt(text.length() - 1) != ' '
                        && text.charAt(text.length() - 1) != '\n') {
                    text.append(' ');
                }

                return;
            }

            if (collapsed.startsWith(" ")
                    && (text.isEmpty() || text.charAt(text.length() - 1) == '\n')) {
                collapsed = collapsed.substring(1);
            }

            text.append(collapsed);
        }

        private void appendLink(Element link) {
            String href = link.attr("href").trim();
            String lower = href.toLowerCase(Locale.ROOT);
            boolean useful =
                    lower.startsWith("http://")
                            || lower.startsWith("https://")
                            || lower.startsWith("mailto:");

            if (useful && !link.text().trim().equals(href)) {
                text.append(" (").append(href).append(')');
            }
        }

        private void newLine() {
            if (!text.isEmpty() && text.charAt(text.length() - 1) != '\n') {
                text.append('\n');
            }
        }
    }
}
