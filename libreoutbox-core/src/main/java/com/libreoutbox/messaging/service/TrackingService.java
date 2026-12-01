// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.CounterMetric;
import com.libreoutbox.messaging.model.EventSource;
import com.libreoutbox.messaging.model.MessageEventType;
import com.libreoutbox.messaging.policy.PrivacyProxyPolicy;
import com.libreoutbox.messaging.policy.UrlRedaction;
import com.libreoutbox.messaging.repository.MessageEventRepository;
import com.libreoutbox.messaging.repository.MessageRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Open and click tracking for the public {@code /t/**} endpoints. The tracking token identifies the
 * message; redirects only go to links stored with it.
 *
 * <p>Events are deduplicated so repeated opens and clicks keep the tables bounded: at most one
 * {@code OPENED} event per message for people and one for privacy proxies, and one {@code CLICKED}
 * event per distinct link. The {@code email.opened} and {@code email.clicked} events of the contact
 * are recorded with the first of each.
 *
 * <p>Each message records opens and clicks from one source only ({@code Message.getOpenTracking()},
 * {@code Message.getClickTracking()}): LibreOutbox's pixel and redirects, or the provider's
 * feedback. Events from the other source are ignored, so a provider that tracks on its own as well
 * never doubles the counts; untracked messages (test copies, tracking turned off) record none.
 * Counters count the first open, the first human open and the first click of a message only.
 */
@Service
@RequiredArgsConstructor
public class TrackingService {
    private final MessageRepository messages;
    private final MessageEventRepository events;
    private final MessageEventRecorder recorder;
    private final EmailSystemEvents systemEvents;
    private final MessageCounters counters;
    private final Clock clock;

    /** Records an open of the message with the token; unknown tokens are ignored. */
    @Transactional
    public void recordOpen(String token, String userAgent) {
        find(token)
                .ifPresent(
                        message -> recordOpen(message, PrivacyProxyPolicy.isAutomated(userAgent)));
    }

    /**
     * Records a click on the link with the index and returns its stored URL, or empty for an
     * unknown token or index (also after the content retention cleared the links).
     */
    @Transactional
    public Optional<String> recordClick(String token, int index) {
        Optional<Message> message = find(token);

        if (message.isEmpty() || index < 0) {
            return Optional.empty();
        }

        List<String> links = message.get().getLinks();

        if (links == null || index >= links.size()) {
            return Optional.empty();
        }

        String url = links.get(index);
        recordClick(message.get(), url);

        return Optional.of(url);
    }

    private void recordOpen(Message message, boolean automated) {
        applyOpen(message, automated, clock.instant(), EventSource.LIBREOUTBOX);
    }

    /**
     * Records an open of a locked message (from the tracking pixel or provider feedback); at most
     * one event per message for people and one for privacy proxies. Ignored unless the message's
     * opens are tracked by the source.
     */
    public void applyOpen(Message message, boolean automated, Instant now, EventSource source) {
        if (!message.getOpenTracking().accepts(source)) {
            return;
        }

        if (events.existsByMessageIdAndTypeAndAutomated(
                message.getId(), MessageEventType.OPENED, automated)) {
            return;
        }

        recorder.record(message, MessageEventType.OPENED, automated, null, now, source);

        if (message.markOpened(now)) {
            systemEvents.record(EmailSystemEvents.OPENED, message, Map.of("automated", automated));
            counters.count(message.getWorkspaceId(), message.getCampaignId(), CounterMetric.OPENED);
        }

        // The first open of its kind for this message (checked above): count the first human open.
        if (!automated) {
            counters.count(
                    message.getWorkspaceId(), message.getCampaignId(), CounterMetric.HUMAN_OPENED);
        }
    }

    private void recordClick(Message message, String url) {
        applyClick(message, url, clock.instant(), EventSource.LIBREOUTBOX);
    }

    /**
     * Records a click on a link of a locked message (from the redirect or provider feedback); at
     * most one event per distinct link. Ignored unless the message's clicks are tracked by the
     * source.
     */
    public void applyClick(Message message, String url, Instant now, EventSource source) {
        if (!message.getClickTracking().accepts(source)) {
            return;
        }

        String redacted = Objects.requireNonNullElse(UrlRedaction.redact(url), "");

        if (events.existsByMessageIdAndTypeAndUrl(
                message.getId(), MessageEventType.CLICKED, redacted)) {
            return;
        }

        recorder.record(message, MessageEventType.CLICKED, false, redacted, now, source);

        if (message.markClicked(now)) {
            counters.count(
                    message.getWorkspaceId(), message.getCampaignId(), CounterMetric.CLICKED);
        }

        systemEvents.record(EmailSystemEvents.CLICKED, message, Map.of("url", redacted));
    }

    private Optional<Message> find(String token) {
        if (!MessageTokens.isWellFormed(token)) {
            return Optional.empty();
        }

        return messages.findLockedByTrackingTokenHash(MessageTokens.hash(token));
    }
}
