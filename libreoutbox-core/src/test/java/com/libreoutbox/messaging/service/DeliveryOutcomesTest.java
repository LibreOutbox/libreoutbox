// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import static com.libreoutbox.messaging.service.MessagingFixtures.NOW;
import static com.libreoutbox.messaging.service.MessagingFixtures.WORKSPACE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.config.TestProperties;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.messaging.entity.DeliveryQueueEntry;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.AttemptOutcome;
import com.libreoutbox.messaging.model.DeliveryOutcome;
import com.libreoutbox.messaging.model.LaneBatch;
import com.libreoutbox.messaging.model.MessageStatus;
import com.libreoutbox.messaging.repository.DeliveryAttemptRepository;
import com.libreoutbox.messaging.repository.DeliveryLaneRepository;
import com.libreoutbox.messaging.repository.DeliveryQueueRepository;
import com.libreoutbox.messaging.repository.MessageRepository;
import com.libreoutbox.templates.model.TemplateCategory;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class DeliveryOutcomesTest {
    private final MessageRepository messages = mock(MessageRepository.class);
    private final DeliveryQueueRepository queue = mock(DeliveryQueueRepository.class);
    private final ContactService contacts = mock(ContactService.class);
    private final DeliveryOutcomes outcomes =
            new DeliveryOutcomes(
                    messages,
                    queue,
                    mock(DeliveryLaneRepository.class),
                    mock(DeliveryAttemptRepository.class),
                    mock(MessageEventRecorder.class),
                    mock(EmailSystemEvents.class),
                    contacts,
                    mock(MessageCounters.class),
                    Clock.fixed(NOW, ZoneOffset.UTC),
                    TestProperties.defaults());

    @Test
    void given_bouncedMessageWithRecipient_when_record_then_contactIsMarkedBounced() {
        // GIVEN
        Message message = MessagingFixtures.queuedMessage(TemplateCategory.TRANSACTIONAL);
        LaneBatch batch = claimed(message);

        // WHEN
        outcomes.record(batch, List.of(bounced(message)), true);

        // THEN
        verify(contacts).markBounced(WORKSPACE, "ada@example.com");
        assertThat(message.getStatus()).isEqualTo(MessageStatus.FAILED);
    }

    @Test
    void given_bouncedMessageWithErasedRecipient_when_record_then_failsWithoutMarkingContact() {
        // GIVEN
        Message message = MessagingFixtures.queuedMessage(TemplateCategory.TRANSACTIONAL);
        ReflectionTestUtils.setField(message, "recipient", null);
        LaneBatch batch = claimed(message);

        // WHEN
        outcomes.record(batch, List.of(bounced(message)), true);

        // THEN
        verify(contacts, never()).markBounced(any(), any());
        assertThat(message.getStatus()).isEqualTo(MessageStatus.FAILED);
    }

    private LaneBatch claimed(Message message) {
        UUID token = UUID.randomUUID();
        DeliveryQueueEntry entry =
                new DeliveryQueueEntry(
                        message.getId(), WORKSPACE, UUID.randomUUID(), UUID.randomUUID(), 0, NOW);
        entry.claim(token, NOW.plusSeconds(60));
        when(queue.findClaimed(List.of(message.getId()), token)).thenReturn(List.of(entry));
        when(messages.findAllById(any())).thenReturn(List.of(message));

        return new LaneBatch(
                WORKSPACE,
                UUID.randomUUID(),
                token,
                List.of(new LaneBatch.ClaimedEntry(message.getId(), 1, false)));
    }

    private static DeliveryOutcome bounced(Message message) {
        return new DeliveryOutcome.Stopped(
                message.getId(),
                MessageStatus.FAILED,
                "SMTP_RECIPIENT_REJECTED",
                AttemptOutcome.BOUNCED);
    }
}
