// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import static com.libreoutbox.messaging.service.MessagingFixtures.NOW;
import static com.libreoutbox.messaging.service.MessagingFixtures.WORKSPACE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.messaging.config.FeedbackProperties;
import com.libreoutbox.messaging.entity.FeedbackInboxEntry;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.entity.ProviderFeedbackEvent;
import com.libreoutbox.messaging.repository.FeedbackInboxRepository;
import com.libreoutbox.messaging.repository.MessageRepository;
import com.libreoutbox.messaging.repository.ProviderFeedbackEventRepository;
import com.libreoutbox.provider.api.FeedbackType;
import com.libreoutbox.templates.model.TemplateCategory;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Limit;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

class FeedbackProcessorTest {
    private final FeedbackInboxRepository inbox = mock(FeedbackInboxRepository.class);
    private final ProviderFeedbackEventRepository events =
            mock(ProviderFeedbackEventRepository.class);
    private final MessageRepository messages = mock(MessageRepository.class);
    private final MessageFeedbackApplier applier = mock(MessageFeedbackApplier.class);
    private final List<ProviderFeedbackEvent> storedEvents = new ArrayList<>();
    private final FeedbackProcessor processor =
            new FeedbackProcessor(
                    inbox,
                    events,
                    messages,
                    applier,
                    Clock.fixed(NOW, ZoneOffset.UTC),
                    new FeedbackProperties(1_048_576, 1200, 500, 8),
                    mock(PlatformTransactionManager.class));

    @Test
    void given_entryWhoseApplicationFails_when_processBatch_then_otherEntriesAreApplied() {
        // GIVEN
        Message failing = sentMessage();
        Message working = sentMessage();
        FeedbackInboxEntry failingEntry = stored(failing);
        FeedbackInboxEntry workingEntry = stored(working);
        when(inbox.findDue(eq(NOW), any(Limit.class)))
                .thenReturn(List.of(failingEntry, workingEntry));
        doThrow(new IllegalStateException("boom"))
                .when(applier)
                .apply(eq(failing), any(), any(), any(), anyBoolean(), any());

        // WHEN
        int processed = processor.processBatch();

        // THEN
        assertThat(processed).isEqualTo(2);
        verify(applier).apply(eq(working), any(), any(), any(), anyBoolean(), any());
        verify(inbox).delete(workingEntry);
        verify(inbox, never()).delete(failingEntry);
        assertThat(failingEntry.getAttempts()).isEqualTo(1);
        assertThat(failingEntry.getAvailableAt()).isAfter(NOW);
    }

    @Test
    void given_entryFailingOnItsLastAttempt_when_processBatch_then_entryIsDropped() {
        // GIVEN
        Message failing = sentMessage();
        FeedbackInboxEntry entry = stored(failing);
        for (int attempt = 0; attempt < 7; attempt++) {
            entry.postpone(NOW);
        }
        when(inbox.findDue(eq(NOW), any(Limit.class))).thenReturn(List.of(entry));
        doThrow(new IllegalStateException("boom"))
                .when(applier)
                .apply(any(), any(), any(), any(), anyBoolean(), any());

        // WHEN
        processor.processBatch();

        // THEN
        verify(inbox).delete(entry);
    }

    @Test
    void given_eventWithoutMessageYet_when_processBatch_then_entryIsPostponed() {
        // GIVEN
        FeedbackInboxEntry entry = stored(null);
        when(inbox.findDue(eq(NOW), any(Limit.class))).thenReturn(List.of(entry));

        // WHEN
        processor.processBatch();

        // THEN
        verify(applier, never()).apply(any(), any(), any(), any(), anyBoolean(), any());
        verify(inbox, never()).delete(entry);
        assertThat(entry.getAttempts()).isEqualTo(1);
    }

    @Test
    void given_entryWithoutStoredEvent_when_processBatch_then_entryIsDropped() {
        // GIVEN
        FeedbackInboxEntry entry = new FeedbackInboxEntry(UUID.randomUUID(), WORKSPACE, NOW);
        when(inbox.findDue(eq(NOW), any(Limit.class))).thenReturn(List.of(entry));
        when(inbox.findById(entry.getEventId())).thenReturn(Optional.of(entry));

        // WHEN
        processor.processBatch();

        // THEN
        verify(inbox).delete(entry);
    }

    @Test
    void given_differentProviderInWorkspace_when_processBatch_then_doesNotApply() {
        // GIVEN
        Message message = sentMessage();
        FeedbackInboxEntry entry = stored(message);
        ReflectionTestUtils.setField(message, "providerId", UUID.randomUUID());
        when(inbox.findDue(eq(NOW), any(Limit.class))).thenReturn(List.of(entry));

        // WHEN
        processor.processBatch();

        // THEN
        verify(applier, never()).apply(any(), any(), any(), any(), anyBoolean(), any());
        assertThat(entry.getAttempts()).isEqualTo(1);
    }

    @Test
    void given_queuedMessage_when_processBatch_then_retriesBeforeApplying() {
        // GIVEN
        FeedbackInboxEntry entry = stored(queuedMessage());
        when(inbox.findDue(eq(NOW), any(Limit.class))).thenReturn(List.of(entry));

        // WHEN
        processor.processBatch();

        // THEN
        verify(applier, never()).apply(any(), any(), any(), any(), anyBoolean(), any());
        verify(inbox, never()).delete(entry);
        assertThat(entry.getAttempts()).isEqualTo(1);
        assertThat(entry.getAvailableAt()).isAfter(NOW);
    }

    private static Message queuedMessage() {
        Message message = MessagingFixtures.queuedMessage(TemplateCategory.TRANSACTIONAL);
        ReflectionTestUtils.setField(message, "providerId", UUID.randomUUID());
        return message;
    }

    private static Message sentMessage() {
        Message message = queuedMessage();
        message.markSent("provider-id", NOW, 1);
        return message;
    }

    /** An inbox entry and its stored event referring to the message (or to an unknown one). */
    private FeedbackInboxEntry stored(Message message) {
        UUID messageRef = message != null ? message.getId() : UUID.randomUUID();
        ProviderFeedbackEvent event =
                new ProviderFeedbackEvent(
                        WORKSPACE,
                        message == null ? UUID.randomUUID() : message.getProviderId(),
                        "provider-event",
                        FeedbackType.DELIVERED,
                        null,
                        null,
                        messageRef,
                        NOW,
                        NOW,
                        null,
                        false,
                        null);
        UUID eventId = UUID.randomUUID();
        ReflectionTestUtils.setField(event, "id", eventId);
        FeedbackInboxEntry entry = new FeedbackInboxEntry(eventId, WORKSPACE, NOW);
        storedEvents.add(event);
        when(events.findAllById(any())).thenReturn(storedEvents);
        when(inbox.findById(eventId)).thenReturn(Optional.of(entry));
        when(messages.findLockedByIdAndWorkspaceId(messageRef, WORKSPACE))
                .thenReturn(Optional.ofNullable(message));

        return entry;
    }
}
