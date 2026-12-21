// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.contacts.model.ContactUnsubscribedEvent.Source;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.contacts.service.SuppressionService;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.CounterMetric;
import com.libreoutbox.messaging.model.EventSource;
import com.libreoutbox.messaging.model.MessageEventType;
import com.libreoutbox.messaging.repository.MessageEventRepository;
import com.libreoutbox.provider.api.BounceType;
import com.libreoutbox.provider.api.FeedbackType;
import java.time.Instant;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Applies one normalized provider event to a locked message, in the caller's transaction: message
 * events (each kind at most once per message, so redelivered or repeated events change nothing),
 * counters, {@code email.*} events (which sequences react to) and contact consequences: a hard
 * bounce or complaint suppresses the address, soft bounces count towards suppression, an
 * unsubscribe withdraws marketing consent. Opens and clicks are recorded only for messages whose
 * opens or clicks the provider tracks ({@code TrackingMode.PROVIDER}); with LibreOutbox tracking
 * they are ignored, so nothing is counted twice. {@code MessageEventRecorded} is published for
 * every new message event.
 */
@Component
@RequiredArgsConstructor
public class MessageFeedbackApplier {
    /** Error code of messages the provider reported as hard-bounced after submission. */
    public static final String HARD_BOUNCE = "HARD_BOUNCE";

    private final MessageEventRepository events;
    private final MessageEventRecorder recorder;
    private final EmailSystemEvents systemEvents;
    private final MessageCounters counters;
    private final TrackingService tracking;
    private final UnsubscribeService unsubscribes;
    private final ContactService contacts;
    private final SuppressionService suppressions;

    public void apply(
            Message message,
            FeedbackType type,
            BounceType bounce,
            String url,
            boolean automated,
            Instant at) {
        switch (type) {
            case DELIVERED ->
                    once(
                            message,
                            MessageEventType.DELIVERED,
                            at,
                            () -> {
                                counters.count(
                                        message.getWorkspaceId(),
                                        message.getCampaignId(),
                                        CounterMetric.DELIVERED);
                                systemEvents.record(EmailSystemEvents.DELIVERED, message);
                            });
            case OPENED -> tracking.applyOpen(message, automated, at, EventSource.PROVIDER);
            case CLICKED -> clicked(message, url, at);
            case BOUNCED -> bounced(message, bounce, at);
            case COMPLAINED ->
                    once(
                            message,
                            MessageEventType.COMPLAINED,
                            at,
                            () -> {
                                counters.count(
                                        message.getWorkspaceId(),
                                        message.getCampaignId(),
                                        CounterMetric.COMPLAINED);
                                systemEvents.record(EmailSystemEvents.COMPLAINED, message);
                                withRecipient(
                                        message,
                                        recipient ->
                                                contacts.markComplained(
                                                        message.getWorkspaceId(), recipient));
                            });
            case UNSUBSCRIBED ->
                    unsubscribes.unsubscribe(message, EventSource.PROVIDER, Source.PROVIDER);
            case REJECTED ->
                    once(
                            message,
                            MessageEventType.FAILED,
                            at,
                            () -> {
                                // Submission was already counted. Keep its final status and
                                // preview.
                                message.recordProviderError("PROVIDER_REJECTED");
                                systemEvents.record(EmailSystemEvents.FAILED, message);
                            });
            case DEFERRED -> once(message, MessageEventType.DEFERRED, at, () -> {});
        }
    }

    private void clicked(Message message, String url, Instant at) {
        if (url != null) {
            tracking.applyClick(message, url, at, EventSource.PROVIDER);
        }
    }

    private void bounced(Message message, BounceType bounce, Instant at) {
        if (bounce == BounceType.SOFT) {
            withRecipient(
                    message,
                    recipient ->
                            suppressions.recordSoftBounce(message.getWorkspaceId(), recipient));

            return;
        }

        once(
                message,
                MessageEventType.BOUNCED,
                at,
                () -> {
                    message.recordProviderError(HARD_BOUNCE);
                    counters.count(
                            message.getWorkspaceId(),
                            message.getCampaignId(),
                            CounterMetric.BOUNCED);
                    systemEvents.record(EmailSystemEvents.BOUNCED, message);
                    withRecipient(
                            message,
                            recipient -> contacts.markBounced(message.getWorkspaceId(), recipient));
                });
    }

    private void once(Message message, MessageEventType type, Instant at, Runnable firstTime) {
        if (!events.existsByMessageIdAndType(message.getId(), type)) {
            recorder.record(message, type, at, EventSource.PROVIDER);
            firstTime.run();
        }
    }

    private static void withRecipient(Message message, Consumer<String> action) {
        if (message.getRecipient() != null) {
            action.accept(message.getRecipient());
        }
    }
}
