// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.config.PaginationProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.contacts.model.ContactReference;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.model.ContactStatus;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.events.api.dto.EventAcceptedResponse;
import com.libreoutbox.events.api.dto.EventContactRequest;
import com.libreoutbox.events.api.dto.TrackEventRequest;
import com.libreoutbox.events.entity.IncomingEvent;
import com.libreoutbox.events.model.EventRecorded;
import com.libreoutbox.events.repository.IncomingEventRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

@ExtendWith(MockitoExtension.class)
class EventServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID CONTACT = UUID.randomUUID();
    private static final EventContactRequest ADA =
            new EventContactRequest(null, "ada@example.com", null);

    @Mock private IncomingEventRepository events;
    @Mock private ContactService contacts;
    @Mock private ApplicationEventPublisher publisher;
    @Mock private PlatformTransactionManager transactions;
    @Mock private TransactionStatus transaction;

    private EventService service;

    @BeforeEach
    void setUp() {
        service =
                new EventService(
                        events,
                        contacts,
                        publisher,
                        Clock.fixed(NOW, ZoneOffset.UTC),
                        new PaginationProperties(20, 100),
                        transactions);
    }

    @Test
    void given_newEvent_when_record_then_storedAndPublishedWithResolvedContact() {
        // GIVEN
        inTransaction();
        when(events.findByWorkspaceIdAndEventId(WORKSPACE, "evt-1")).thenReturn(Optional.empty());
        when(contacts.resolve(WORKSPACE, new ContactReference(null, "ada@example.com", null), true))
                .thenReturn(contact());
        savesWithId();

        // WHEN
        EventAcceptedResponse accepted =
                service.record(WORKSPACE, request("order.completed", "evt-1", null));

        // THEN
        assertThat(accepted.duplicate()).isFalse();
        assertThat(accepted.contactId()).isEqualTo(CONTACT);
        ArgumentCaptor<EventRecorded> published = ArgumentCaptor.forClass(EventRecorded.class);
        verify(publisher).publishEvent(published.capture());
        assertThat(published.getValue().name()).isEqualTo("order.completed");
        assertThat(published.getValue().occurredAt()).isEqualTo(NOW);
        assertThat(published.getValue().data()).isEqualTo(Map.of("total", 4242.4242));
        assertThat(published.getValue().toString())
                .doesNotContain("total")
                .doesNotContain("4242.4242");
    }

    @Test
    void given_storedEventId_when_record_then_duplicateWithoutContactOrPublish() {
        // GIVEN
        inTransaction();
        IncomingEvent stored = stored("evt-1");
        when(events.findByWorkspaceIdAndEventId(WORKSPACE, "evt-1"))
                .thenReturn(Optional.of(stored));

        // WHEN
        EventAcceptedResponse accepted =
                service.record(WORKSPACE, request("order.completed", "evt-1", null));

        // THEN
        assertThat(accepted.duplicate()).isTrue();
        assertThat(accepted.id()).isEqualTo(stored.getId());
        verifyNoInteractions(contacts, publisher);
    }

    @Test
    void given_concurrentInsert_when_record_then_winnersEventReturnedAsDuplicate() {
        // GIVEN
        inTransaction();
        IncomingEvent winner = stored("evt-1");
        when(events.findByWorkspaceIdAndEventId(WORKSPACE, "evt-1"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winner));
        when(contacts.resolve(eq(WORKSPACE), any(), anyBoolean())).thenReturn(contact());
        when(events.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup"));

        // WHEN
        EventAcceptedResponse accepted =
                service.record(WORKSPACE, request("order.completed", "evt-1", null));

        // THEN
        assertThat(accepted.duplicate()).isTrue();
        assertThat(accepted.id()).isEqualTo(winner.getId());
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void given_integrityViolationWithoutStoredEvent_when_record_then_rethrown() {
        // GIVEN
        inTransaction();
        when(events.findByWorkspaceIdAndEventId(eq(WORKSPACE), anyString()))
                .thenReturn(Optional.empty());
        when(contacts.resolve(eq(WORKSPACE), any(), anyBoolean())).thenReturn(contact());
        when(events.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("other"));

        // WHEN
        Throwable thrown =
                catchThrowable(() -> service.record(WORKSPACE, request("a", null, null)));

        // THEN
        assertThat(thrown).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void given_noEventId_when_record_then_generatedId() {
        // GIVEN
        inTransaction();
        when(events.findByWorkspaceIdAndEventId(eq(WORKSPACE), anyString()))
                .thenReturn(Optional.empty());
        when(contacts.resolve(eq(WORKSPACE), any(), anyBoolean())).thenReturn(contact());
        savesWithId();

        // WHEN
        EventAcceptedResponse accepted = service.record(WORKSPACE, request("a", null, null));

        // THEN
        assertThat(accepted.eventId()).startsWith("evt_");
    }

    @Test
    void given_reservedName_when_record_then_rejectedBeforeAnyWork() {
        // WHEN
        Throwable thrown =
                catchThrowable(
                        () -> service.record(WORKSPACE, request("email.delivered", "evt-1", null)));

        // THEN
        assertThat(thrown)
                .isInstanceOfSatisfying(
                        ApiException.class,
                        exception ->
                                assertThat(exception.fieldErrors().getFirst().code())
                                        .isEqualTo("RESERVED"));
        verifyNoInteractions(events, contacts, transactions);
    }

    @Test
    void given_futureOccurredAt_when_record_then_rangeError() {
        // WHEN
        Throwable thrown =
                catchThrowable(() ->
                        service.record(WORKSPACE, request("a", "evt-1", NOW.plusSeconds(3600))));

        // THEN
        assertThat(thrown)
                .isInstanceOfSatisfying(
                        ApiException.class,
                        exception ->
                                assertThat(exception.fieldErrors().getFirst().field())
                                        .isEqualTo("occurredAt"));
    }

    @Test
    void given_reservedName_when_recordSystemEvent_then_storedWithoutFlushAndPublished() {
        // GIVEN
        when(events.save(any()))
                .thenAnswer(invocation -> {
                    IncomingEvent event = invocation.getArgument(0);
                    ReflectionTestUtils.setField(event, "id", UUID.randomUUID());

                    return event;
                });

        // WHEN
        UUID id = service.recordSystemEvent(WORKSPACE, "email.opened", CONTACT, null);

        // THEN
        assertThat(id).isNotNull();
        ArgumentCaptor<EventRecorded> published = ArgumentCaptor.forClass(EventRecorded.class);
        verify(publisher).publishEvent(published.capture());
        assertThat(published.getValue().storedAt()).isEqualTo(NOW);
        verify(events, never()).saveAndFlush(any());
    }

    @Test
    void given_invalidNameOrData_when_recordSystemEvent_then_rejected() {
        // WHEN
        Throwable badName =
                catchThrowable(
                        () -> service.recordSystemEvent(WORKSPACE, "bad name", CONTACT, Map.of()));
        Throwable badData =
                catchThrowable(() ->
                        service.recordSystemEvent(
                                WORKSPACE,
                                "email.opened",
                                CONTACT,
                                Map.of("x", "y".repeat(70_000))));

        // THEN
        assertThat(badName).isInstanceOf(IllegalArgumentException.class);
        assertThat(badData).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(events);
    }

    private void inTransaction() {
        when(transactions.getTransaction(any())).thenReturn(transaction);
    }

    private void savesWithId() {
        when(events.saveAndFlush(any()))
                .thenAnswer(invocation -> {
                    IncomingEvent event = invocation.getArgument(0);
                    ReflectionTestUtils.setField(event, "id", UUID.randomUUID());

                    return event;
                });
    }

    private static TrackEventRequest request(String name, String eventId, Instant occurredAt) {
        return new TrackEventRequest(
                name, eventId, ADA, null, Map.of("total", 4242.4242), occurredAt);
    }

    private static IncomingEvent stored(String eventId) {
        IncomingEvent event =
                new IncomingEvent(
                        WORKSPACE, eventId, "order.completed", CONTACT, null, Map.of(), NOW);
        ReflectionTestUtils.setField(event, "id", UUID.randomUUID());

        return event;
    }

    private static ContactSnapshot contact() {
        return new ContactSnapshot(
                CONTACT,
                WORKSPACE,
                "ada@example.com",
                null,
                true,
                ContactStatus.ACTIVE,
                Map.of(),
                NOW,
                NOW);
    }
}
