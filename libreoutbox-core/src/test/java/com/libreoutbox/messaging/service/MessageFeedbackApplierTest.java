// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import static com.libreoutbox.messaging.service.MessagingFixtures.NOW;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.contacts.service.SuppressionService;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.CounterMetric;
import com.libreoutbox.messaging.model.EventSource;
import com.libreoutbox.messaging.model.MessageEventType;
import com.libreoutbox.messaging.model.TrackingMode;
import com.libreoutbox.messaging.repository.MessageEventRepository;
import com.libreoutbox.messaging.repository.MessageRepository;
import com.libreoutbox.provider.api.FeedbackType;
import java.time.Clock;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class MessageFeedbackApplierTest {
    private final MessageEventRepository events = mock(MessageEventRepository.class);
    private final MessageEventRecorder recorder = mock(MessageEventRecorder.class);
    private final EmailSystemEvents systemEvents = mock(EmailSystemEvents.class);
    private final MessageCounters counters = mock(MessageCounters.class);
    private final UnsubscribeService unsubscribes = mock(UnsubscribeService.class);
    private final MessageFeedbackApplier applier =
            new MessageFeedbackApplier(
                    events,
                    recorder,
                    systemEvents,
                    counters,
                    new TrackingService(
                            mock(MessageRepository.class),
                            events,
                            recorder,
                            systemEvents,
                            counters,
                            Clock.fixed(NOW, ZoneOffset.UTC)),
                    unsubscribes,
                    mock(ContactService.class),
                    mock(SuppressionService.class));

    @Test
    void given_libreOutboxTracking_when_providerReportsOpenAndClick_then_bothAreIgnored() {
        // GIVEN
        Message message =
                MessagingFixtures.trackedMessage(
                        TrackingMode.LIBREOUTBOX, TrackingMode.LIBREOUTBOX);

        // WHEN
        applier.apply(message, FeedbackType.OPENED, null, null, false, NOW);
        applier.apply(message, FeedbackType.CLICKED, null, "https://example.com/a", false, NOW);

        // THEN
        verify(recorder, never())
                .record(any(), any(), anyBoolean(), any(), any(), any(EventSource.class));
        verify(counters, never()).count(any(), any(), eq(CounterMetric.OPENED));
        verify(counters, never()).count(any(), any(), eq(CounterMetric.CLICKED));
    }

    @Test
    void given_libreOutboxTracking_when_providerReportsDeliveryAndUnsubscribe_then_bothApply() {
        // GIVEN
        Message message =
                MessagingFixtures.trackedMessage(
                        TrackingMode.LIBREOUTBOX, TrackingMode.LIBREOUTBOX);

        // WHEN
        applier.apply(message, FeedbackType.DELIVERED, null, null, false, NOW);
        applier.apply(message, FeedbackType.UNSUBSCRIBED, null, null, false, NOW);

        // THEN
        verify(recorder).record(message, MessageEventType.DELIVERED, NOW, EventSource.PROVIDER);
        verify(counters).count(any(), isNull(), eq(CounterMetric.DELIVERED));
        verify(unsubscribes).unsubscribe(message, EventSource.PROVIDER);
    }

    @Test
    void given_providerTracking_when_providerReportsOpenAndClick_then_bothAreRecorded() {
        // GIVEN
        Message message =
                MessagingFixtures.trackedMessage(TrackingMode.PROVIDER, TrackingMode.PROVIDER);

        // WHEN
        applier.apply(message, FeedbackType.OPENED, null, null, true, NOW);
        applier.apply(message, FeedbackType.CLICKED, null, "https://example.com/a", false, NOW);

        // THEN
        verify(recorder)
                .record(message, MessageEventType.OPENED, true, null, NOW, EventSource.PROVIDER);
        verify(recorder)
                .record(
                        message,
                        MessageEventType.CLICKED,
                        false,
                        "https://example.com/a",
                        NOW,
                        EventSource.PROVIDER);
        verify(counters).count(any(), isNull(), eq(CounterMetric.OPENED));
        verify(counters).count(any(), isNull(), eq(CounterMetric.CLICKED));
        verify(counters, never()).count(any(), isNull(), eq(CounterMetric.HUMAN_OPENED));
    }
}
