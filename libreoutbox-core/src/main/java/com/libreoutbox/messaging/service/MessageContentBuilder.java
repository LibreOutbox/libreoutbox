// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.common.links.EmailLink;
import com.libreoutbox.common.links.WorkspaceEmailLinks;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.messaging.config.MessagingProperties;
import com.libreoutbox.messaging.engine.LinkTracker;
import com.libreoutbox.messaging.engine.TrackedHtml;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.EnqueueCommand;
import com.libreoutbox.messaging.model.MessageContent;
import com.libreoutbox.messaging.model.MessageOrigin;
import com.libreoutbox.messaging.model.TrackingMode;
import com.libreoutbox.templates.model.RenderedEmail;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.service.TemplateVariables;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Builds what a message is rendered from and what is sent: the stored render data ({@code data} and
 * the caller's extra variables), the template variables for one contact at send time ({@code
 * contact}, {@code data}, {@code unsubscribeUrl} and the extra variables), and the tracked email
 * with fresh tracking and unsubscribe tokens, checked against the storage and size limits.
 *
 * <p>Test copies ({@link MessageOrigin#TEST}) are never tracked, like the test sends that are not
 * queued: no open pixel, links keep their original destinations, the unsubscribe link is the inert
 * placeholder and there is no {@code List-Unsubscribe} header.
 */
@Component
@RequiredArgsConstructor
public class MessageContentBuilder {
    static final String DATA = "data";
    static final String VARIABLES = "variables";

    static final int MAX_SUBJECT_CHARS = 2000;

    /** Far beyond what mail clients display (Gmail clips messages above about 100 KB). */
    static final int MAX_BODY_CHARS = 1_000_000;

    static final int MAX_LINKS_JSON_CHARS = 524_288;

    /** Bound of the stored render data (the {@code render_data} column). */
    static final int MAX_RENDER_DATA_CHARS = 262_144;

    private final ContactService contacts;
    private final LinkTracker tracker;
    private final MessagingProperties properties;

    /** The render data stored with an accepted message, or empty when it is too large. */
    public Optional<Map<String, Object>> renderData(EnqueueCommand command) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put(DATA, command.data());
        data.put(VARIABLES, command.variables());

        return Json.write(data).length() <= MAX_RENDER_DATA_CHARS
                ? Optional.of(data)
                : Optional.empty();
    }

    /** The template variables of a message for its contact. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> variables(
            Message message, ContactSnapshot contact, String unsubscribeUrl) {
        Map<String, Object> stored =
                message.getRenderData() == null ? Map.of() : message.getRenderData();
        Map<String, Object> variables = new LinkedHashMap<>();

        if (stored.get(VARIABLES) instanceof Map<?, ?> extra) {
            variables.putAll((Map<String, Object>) extra);
        }

        variables.put(TemplateVariables.CONTACT, contacts.variables(contact));
        variables.put(TemplateVariables.DATA, stored.getOrDefault(DATA, Map.of()));
        variables.put(TemplateVariables.UNSUBSCRIBE_URL, unsubscribeUrl);

        return variables;
    }

    /**
     * The body and {@code List-Unsubscribe} links of a message, both resolved from the same contact
     * snapshot ({@code attributes}); test copies get the inert placeholder and never use live
     * values. A link that reads a contact attribute the contact lacks (or holds an unusable value
     * for) is best effort for transactional messages: the body link is empty and the header is left
     * out. Empty only for a marketing message, which must not be sent without a working opt-out.
     */
    public Optional<UnsubscribeLinks> unsubscribeLinks(
            Message message,
            MessageTokens tokens,
            WorkspaceEmailLinks urls,
            Map<String, Object> attributes) {
        if (!message.getOrigin().isTracked()) {
            return Optional.of(new UnsubscribeLinks(urls.previewUnsubscribe(), null));
        }

        Optional<String> body =
                urls.template(EmailLink.UNSUBSCRIBE)
                        .expandFor(tokens.unsubscribe(), message.getId(), attributes);

        if (!listUnsubscribe(message.getCategory(), message.getOrigin())) {
            return Optional.of(new UnsubscribeLinks(body.orElse(""), null));
        }

        Optional<String> header =
                urls.template(EmailLink.ONE_CLICK_UNSUBSCRIBE)
                        .expandFor(tokens.unsubscribe(), message.getId(), attributes);

        if (message.getCategory() != TemplateCategory.MARKETING) {
            return Optional.of(new UnsubscribeLinks(body.orElse(""), header.orElse(null)));
        }

        return body.flatMap(link -> header.map(oneClick -> new UnsubscribeLinks(link, oneClick)));
    }

    /** Per-message links, never logged. */
    public record UnsubscribeLinks(String body, @Nullable String header) {
        @Override
        public String toString() {
            return "UnsubscribeLinks[redacted]";
        }
    }

    /**
     * The email to send, with LibreOutbox's open pixel and click redirects where the message's
     * tracking modes ask for them (decided when it was accepted, see {@code TrackingPolicy}), or
     * empty when it is too large to store or send. Messages tracked by the provider, untracked
     * messages and test copies keep their HTML unchanged. Every link comes from the workspace's
     * links ({@code urls}), resolved once per batch.
     */
    public Optional<BuiltEmail> build(
            RenderedEmail email,
            Message message,
            MessageTokens tokens,
            WorkspaceEmailLinks urls,
            UnsubscribeLinks unsubscribe) {
        TrackedHtml html =
                tracker.track(
                        email.html(),
                        urls,
                        tokens.tracking(),
                        message.getClickTracking() == TrackingMode.LIBREOUTBOX,
                        message.getOpenTracking() == TrackingMode.LIBREOUTBOX);
        MessageContent content =
                new MessageContent(
                        email.subject(),
                        html.links(),
                        MessageTokens.hash(tokens.tracking()),
                        MessageTokens.hash(tokens.unsubscribe()));
        boolean tooLarge =
                email.subject().length() > MAX_SUBJECT_CHARS
                        || html.html().length() > MAX_BODY_CHARS
                        || (email.text() != null && email.text().length() > MAX_BODY_CHARS)
                        || linksJsonLength(html.links()) > MAX_LINKS_JSON_CHARS;

        return tooLarge
                ? Optional.empty()
                : Optional.of(
                        new BuiltEmail(content, html.html(), email.text(), unsubscribe.header()));
    }

    private boolean listUnsubscribe(TemplateCategory category, MessageOrigin origin) {
        if (!origin.isTracked()) {
            return false;
        }

        return category == TemplateCategory.MARKETING || properties.transactionalListUnsubscribe();
    }

    private static int linksJsonLength(List<String> links) {
        return links.isEmpty() ? 0 : Json.write(links).length();
    }

    /**
     * A rendered, tracked email ready to send. Never log it.
     *
     * @param content what is kept of it
     * @param html the tracked HTML body
     * @param text the plain-text body, or {@code null}
     * @param listUnsubscribeUrl the {@code List-Unsubscribe} one-click URL, or {@code null}
     */
    public record BuiltEmail(
            MessageContent content, String html, String text, String listUnsubscribeUrl) {
        @Override
        public String toString() {
            return "BuiltEmail[" + content + "]";
        }
    }
}
