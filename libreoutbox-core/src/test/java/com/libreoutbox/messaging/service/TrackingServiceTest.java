// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import static com.libreoutbox.messaging.service.MessagingFixtures.NOW;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.CounterMetric;
import com.libreoutbox.messaging.model.EventSource;
import com.libreoutbox.messaging.model.MessageEventType;
import com.libreoutbox.messaging.model.MessageOrigin;
import com.libreoutbox.messaging.model.TrackingMode;
import com.libreoutbox.messaging.repository.MessageEventRepository;
import com.libreoutbox.messaging.repository.MessageRepository;
import com.libreoutbox.templates.model.TemplateCategory;
import java.time.Clock;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class TrackingServiceTest {
    private static final String URL = "https://example.com/a";

    private final MessageEventRepository events = mock(MessageEventRepository.class);
    private final MessageEventRecorder recorder = mock(MessageEventRecorder.class);
    private final EmailSystemEvents systemEvents = mock(EmailSystemEvents.class);
    private final MessageCounters counters = mock(MessageCounters.class);
    private final TrackingService tracking =
            new TrackingService(
                    mock(MessageRepository.class),
                    events,
                    recorder,
                    systemEvents,
                    counters,
                    Clock.fixed(NOW, ZoneOffset.UTC));

    @ParameterizedTest
    @EnumSource(EventSource.class)
    void given_testCopy_when_openOrClickIsApplied_then_nothingIsRecordedOrCounted(
            EventSource source) {
        // GIVEN
        Message message =
                MessagingFixtures.queuedMessage(TemplateCategory.MARKETING, MessageOrigin.TEST);

        // WHEN
        tracking.applyOpen(message, false, NOW, source);
        tracking.applyClick(message, URL, NOW, source);

        // THEN
        verifyNoInteractions(events, recorder, systemEvents, counters);
    }

    @ParameterizedTest
    @CsvSource({
        "LIBREOUTBOX, LIBREOUTBOX, true",
        "LIBREOUTBOX, PROVIDER, false",
        "PROVIDER, PROVIDER, true",
        "PROVIDER, LIBREOUTBOX, false",
        "NONE, LIBREOUTBOX, false",
        "NONE, PROVIDER, false"
    })
    void given_trackingMode_when_openIsApplied_then_onlyTheMessagesSourceIsRecorded(
            TrackingMode mode, EventSource source, boolean recorded) {
        // GIVEN
        Message message = MessagingFixtures.trackedMessage(mode, mode);

        // WHEN
        tracking.applyOpen(message, false, NOW, source);
        tracking.applyClick(message, URL, NOW, source);

        // THEN
        int times = recorded ? 1 : 0;
        verify(recorder, times(times))
                .record(
                        eq(message),
                        eq(MessageEventType.OPENED),
                        anyBoolean(),
                        isNull(),
                        any(),
                        eq(source));
        verify(recorder, times(times))
                .record(
                        eq(message),
                        eq(MessageEventType.CLICKED),
                        anyBoolean(),
                        anyString(),
                        any(),
                        eq(source));
        verify(counters, times(times)).count(any(), isNull(), eq(CounterMetric.OPENED));
        verify(counters, times(times)).count(any(), isNull(), eq(CounterMetric.CLICKED));
    }

    @Test
    void given_openAlreadyRecorded_when_sameKindOfOpenIsApplied_then_nothingIsCountedAgain() {
        // GIVEN
        Message message =
                MessagingFixtures.trackedMessage(TrackingMode.PROVIDER, TrackingMode.PROVIDER);
        tracking.applyOpen(message, false, NOW, EventSource.PROVIDER);
        when(events.existsByMessageIdAndTypeAndAutomated(
                        message.getId(), MessageEventType.OPENED, false))
                .thenReturn(true);

        // WHEN
        tracking.applyOpen(message, false, NOW.plusSeconds(60), EventSource.PROVIDER);

        // THEN
        verify(counters, times(1)).count(any(), isNull(), eq(CounterMetric.OPENED));
        verify(counters, times(1)).count(any(), isNull(), eq(CounterMetric.HUMAN_OPENED));
    }

    @Test
    void given_proxyOpenFirst_when_humanOpenFollows_then_openIsCountedOnceAndHumanOpenOnce() {
        // GIVEN
        Message message =
                MessagingFixtures.trackedMessage(TrackingMode.LIBREOUTBOX, TrackingMode.NONE);
        tracking.applyOpen(message, true, NOW, EventSource.LIBREOUTBOX);

        // WHEN
        tracking.applyOpen(message, false, NOW.plusSeconds(60), EventSource.LIBREOUTBOX);

        // THEN
        verify(counters, times(1)).count(any(), isNull(), eq(CounterMetric.OPENED));
        verify(counters, times(1)).count(any(), isNull(), eq(CounterMetric.HUMAN_OPENED));
    }

    @Test
    void given_sameProviderLinkWithDifferentQuery_when_applyClick_then_skipsRepeat() {
        // GIVEN
        Message message =
                MessagingFixtures.trackedMessage(TrackingMode.NONE, TrackingMode.PROVIDER);
        when(events.existsByMessageIdAndTypeAndUrl(message.getId(), MessageEventType.CLICKED, URL))
                .thenReturn(true);

        // WHEN
        tracking.applyClick(message, URL + "?source=mobile#news", NOW, EventSource.PROVIDER);

        // THEN
        verifyNoInteractions(recorder, systemEvents, counters);
    }

    @Test
    void given_clickOnSecondLink_when_applied_then_eventIsRecordedButClickIsCountedOnce() {
        // GIVEN
        Message message =
                MessagingFixtures.trackedMessage(TrackingMode.NONE, TrackingMode.LIBREOUTBOX);
        tracking.applyClick(message, URL, NOW, EventSource.LIBREOUTBOX);

        // WHEN
        tracking.applyClick(
                message, "https://example.com/b", NOW.plusSeconds(5), EventSource.LIBREOUTBOX);

        // THEN
        verify(recorder, times(2))
                .record(
                        eq(message),
                        eq(MessageEventType.CLICKED),
                        eq(false),
                        anyString(),
                        any(),
                        eq(EventSource.LIBREOUTBOX));
        verify(counters, times(1)).count(any(), isNull(), eq(CounterMetric.CLICKED));
        verify(counters, never()).count(any(), isNull(), eq(CounterMetric.OPENED));
    }
}
