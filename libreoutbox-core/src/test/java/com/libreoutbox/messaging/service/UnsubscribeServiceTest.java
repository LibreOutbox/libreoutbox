// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import static com.libreoutbox.messaging.service.MessagingFixtures.CONTACT;
import static com.libreoutbox.messaging.service.MessagingFixtures.NOW;
import static com.libreoutbox.messaging.service.MessagingFixtures.WORKSPACE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.directory.WorkspaceDirectory;
import com.libreoutbox.contacts.model.ContactStatus;
import com.libreoutbox.contacts.model.ContactUnsubscribedEvent.Source;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.CounterMetric;
import com.libreoutbox.messaging.model.EventSource;
import com.libreoutbox.messaging.model.MessageEventType;
import com.libreoutbox.messaging.repository.MessageEventRepository;
import com.libreoutbox.messaging.repository.MessageRepository;
import com.libreoutbox.templates.model.TemplateCategory;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class UnsubscribeServiceTest {
    private final MessageRepository messages = mock(MessageRepository.class);
    private final MessageEventRepository events = mock(MessageEventRepository.class);
    private final MessageEventRecorder recorder = mock(MessageEventRecorder.class);
    private final EmailSystemEvents systemEvents = mock(EmailSystemEvents.class);
    private final ContactService contacts = mock(ContactService.class);
    private final MessageCounters counters = mock(MessageCounters.class);
    private final UnsubscribeService service =
            new UnsubscribeService(
                    messages,
                    events,
                    recorder,
                    systemEvents,
                    contacts,
                    mock(WorkspaceDirectory.class),
                    counters,
                    Clock.fixed(NOW, ZoneOffset.UTC));

    @ParameterizedTest
    @EnumSource(
            value = Source.class,
            names = {"UNSUBSCRIBE", "PROVIDER", "COMPLAINT"})
    void given_message_when_unsubscribe_then_contactUnsubscribedWithGivenSource(Source source) {
        // GIVEN
        Message message = message();

        // WHEN
        service.unsubscribe(message, EventSource.PROVIDER, source);

        // THEN
        verify(contacts).unsubscribe(WORKSPACE, CONTACT, source, message.getId());
        verify(recorder).record(message, MessageEventType.UNSUBSCRIBED, NOW, EventSource.PROVIDER);
        verify(systemEvents).record(EmailSystemEvents.UNSUBSCRIBED, message);
        verify(counters).count(WORKSPACE, message.getCampaignId(), CounterMetric.UNSUBSCRIBED);
    }

    @Test
    void given_alreadyRecordedUnsubscribe_when_unsubscribeAgain_then_recordedOnce() {
        // GIVEN
        Message message = message();
        when(events.existsByMessageIdAndType(message.getId(), MessageEventType.UNSUBSCRIBED))
                .thenReturn(false, true);

        // WHEN
        service.unsubscribe(message, EventSource.LIBREOUTBOX, Source.UNSUBSCRIBE);
        service.unsubscribe(message, EventSource.LIBREOUTBOX, Source.UNSUBSCRIBE);

        // THEN
        verify(contacts, times(2))
                .unsubscribe(WORKSPACE, CONTACT, Source.UNSUBSCRIBE, message.getId());
        verify(recorder, times(1))
                .record(
                        any(Message.class),
                        any(MessageEventType.class),
                        any(Instant.class),
                        any(EventSource.class));
        verify(systemEvents, times(1)).record(any(String.class), any(Message.class));
        verify(counters, times(1)).count(any(), any(), any());
    }

    @Test
    void given_erasedContact_when_unsubscribe_then_onlyMessageEventIsRecorded() {
        // GIVEN
        Message message = message();
        when(contacts.find(WORKSPACE, CONTACT)).thenReturn(Optional.empty());

        // WHEN
        service.unsubscribe(message, EventSource.LIBREOUTBOX, Source.UNSUBSCRIBE);

        // THEN
        verify(contacts, never()).unsubscribe(any(), any(), any(), any());
        verify(recorder)
                .record(message, MessageEventType.UNSUBSCRIBED, NOW, EventSource.LIBREOUTBOX);
    }

    @Test
    void given_messageOfContact_when_unsubscribeContact_then_unsubscribedAndAttributed() {
        // GIVEN
        Message message = message();
        when(messages.findLockedByIdAndWorkspaceId(message.getId(), WORKSPACE))
                .thenReturn(Optional.of(message));

        // WHEN
        service.unsubscribe(WORKSPACE, CONTACT, message.getId(), Source.API);

        // THEN
        verify(contacts).unsubscribe(WORKSPACE, CONTACT, Source.API, message.getId());
        verify(recorder)
                .record(message, MessageEventType.UNSUBSCRIBED, NOW, EventSource.LIBREOUTBOX);
    }

    @Test
    void given_messageOfAnotherContact_when_unsubscribeContact_then_messageIsIgnored() {
        // GIVEN
        Message message = message();
        UUID other = UUID.randomUUID();
        when(messages.findLockedByIdAndWorkspaceId(message.getId(), WORKSPACE))
                .thenReturn(Optional.of(message));

        // WHEN
        service.unsubscribe(WORKSPACE, other, message.getId(), Source.API);

        // THEN
        verify(contacts).unsubscribe(WORKSPACE, other, Source.API, null);
        verify(recorder, never()).record(any(), any(), any(), any());
    }

    @Test
    void given_noMessage_when_unsubscribeContact_then_onlyContactChanges() {
        // WHEN
        service.unsubscribe(WORKSPACE, CONTACT, null, Source.API);

        // THEN
        verify(contacts).unsubscribe(WORKSPACE, CONTACT, Source.API, null);
        verify(recorder, never()).record(any(), any(), any(), any());
    }

    private Message message() {
        Message message = MessagingFixtures.queuedMessage(TemplateCategory.MARKETING);
        when(contacts.find(WORKSPACE, CONTACT))
                .thenReturn(Optional.of(MessagingFixtures.contact(true, ContactStatus.ACTIVE)));

        return message;
    }
}
