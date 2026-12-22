// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.contacts.api.dto.UpdateContactRequest;
import com.libreoutbox.contacts.entity.Contact;
import com.libreoutbox.contacts.model.ContactReference;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.model.ContactStatus;
import com.libreoutbox.contacts.model.ContactUnsubscribedEvent;
import com.libreoutbox.contacts.model.ContactUpdatedEvent;
import com.libreoutbox.contacts.model.EmailSuppressedEvent;
import com.libreoutbox.contacts.model.SuppressionReason;
import com.libreoutbox.contacts.model.SuppressionRemovedEvent;
import com.libreoutbox.contacts.repository.ContactRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

@ExtendWith(MockitoExtension.class)
class ContactServiceTest {
    private static final UUID MESSAGE = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final UUID WORKSPACE = UUID.randomUUID();

    @Mock private ContactRepository contacts;
    @Mock private ContactCreator creator;
    @Mock private SuppressionService suppressions;
    @Mock private ApplicationEventPublisher events;
    @Mock private AuditService audit;
    @Mock private PlatformTransactionManager transactions;

    private ContactService service;

    @BeforeEach
    void setUp() {
        service =
                new ContactService(
                        contacts,
                        creator,
                        suppressions,
                        events,
                        audit,
                        Clock.fixed(NOW, ZoneOffset.UTC),
                        transactions);
    }

    @Test
    void given_contact_when_applyUpdate_then_attributesMergedAndUpdateAnnounced() {
        // GIVEN
        Contact contact = contact("ada@example.com", true, Map.of("a", 1, "b", 2));
        lock(contact);
        Map<String, Object> patch = new HashMap<>();
        patch.put("a", null);
        patch.put("c", "new");

        // WHEN
        ContactSnapshot snapshot = service.applyUpdate(WORKSPACE, contact.getId(), patch, null);

        // THEN
        assertThat(snapshot.attributes()).isEqualTo(Map.of("b", 2, "c", "new"));
        verify(events).publishEvent(new ContactUpdatedEvent(WORKSPACE, contact.getId()));
    }

    @Test
    void given_sameValues_when_applyUpdate_then_nothingAnnounced() {
        // GIVEN
        Contact contact = contact("ada@example.com", true, Map.of("a", 1));
        lock(contact);

        // WHEN
        service.applyUpdate(WORKSPACE, contact.getId(), Map.of("a", 1), true);

        // THEN
        verify(events, never()).publishEvent(any());
    }

    @Test
    void given_invalidAttributes_when_applyUpdate_then_validationFailed() {
        // WHEN
        Throwable thrown =
                catchThrowable(() ->
                        service.applyUpdate(
                                WORKSPACE, UUID.randomUUID(), Map.of("bad key", 1), null));

        // THEN
        assertThat(thrown)
                .isInstanceOfSatisfying(
                        ApiException.class,
                        exception ->
                                assertThat(exception.fieldErrors().getFirst().field())
                                        .isEqualTo("attributes"));
    }

    @Test
    void given_mergeExceedingLimits_when_applyUpdate_then_validationFailed() {
        // GIVEN
        Contact contact = contact("ada@example.com", true, Map.of("a", "x".repeat(40_000)));
        lock(contact);

        // WHEN
        Throwable thrown =
                catchThrowable(() ->
                        service.applyUpdate(
                                WORKSPACE, contact.getId(), Map.of("b", "y".repeat(40_000)), null));

        // THEN
        assertThat(thrown).isInstanceOf(ApiException.class);
    }

    @Test
    void given_subscribedContact_when_unsubscribe_then_unsubscribedOnceWithTimestamp() {
        // GIVEN
        Contact contact = contact("ada@example.com", true, Map.of());
        lock(contact);
        when(suppressions.activeReason(WORKSPACE, "ada@example.com")).thenReturn(Optional.empty());

        // WHEN
        service.unsubscribe(
                WORKSPACE, contact.getId(), ContactUnsubscribedEvent.Source.UNSUBSCRIBE, MESSAGE);
        service.unsubscribe(
                WORKSPACE, contact.getId(), ContactUnsubscribedEvent.Source.UNSUBSCRIBE, MESSAGE);

        // THEN
        assertThat(contact.isSubscribed()).isFalse();
        assertThat(contact.getStatus()).isEqualTo(ContactStatus.UNSUBSCRIBED);
        assertThat(contact.getUnsubscribedAt()).isEqualTo(NOW);
        verify(events)
                .publishEvent(
                        new ContactUnsubscribedEvent(
                                WORKSPACE,
                                contact.getId(),
                                ContactUnsubscribedEvent.Source.UNSUBSCRIBE,
                                MESSAGE));
    }

    @ParameterizedTest
    @EnumSource(
            value = ContactUnsubscribedEvent.Source.class,
            names = {"API", "MCP", "DASHBOARD"})
    void given_subscribedContact_when_updateWithdrawsConsent_then_callerIsTheSource(
            ContactUnsubscribedEvent.Source source) {
        // GIVEN
        Contact contact = contact("ada@example.com", true, Map.of());
        lock(contact);
        when(suppressions.activeReason(WORKSPACE, "ada@example.com")).thenReturn(Optional.empty());

        // WHEN
        service.update(
                WORKSPACE,
                contact.getId(),
                new UpdateContactRequest(null, null, false, null),
                source);

        // THEN
        assertThat(contact.isSubscribed()).isFalse();
        verify(events)
                .publishEvent(new ContactUnsubscribedEvent(WORKSPACE, contact.getId(), source));
    }

    @Test
    void given_unsubscribedContact_when_updateSubscribes_then_noUnsubscribeEvent() {
        // GIVEN
        Contact contact = contact("ada@example.com", false, Map.of());
        lock(contact);
        when(suppressions.activeReason(WORKSPACE, "ada@example.com")).thenReturn(Optional.empty());

        // WHEN
        service.update(
                WORKSPACE,
                contact.getId(),
                new UpdateContactRequest(null, null, true, null),
                ContactUnsubscribedEvent.Source.API);

        // THEN
        assertThat(contact.isSubscribed()).isTrue();
        verify(events, never()).publishEvent(any(ContactUnsubscribedEvent.class));
    }

    @Test
    void given_unknownContact_when_unsubscribe_then_notFound() {
        // GIVEN
        UUID id = UUID.randomUUID();
        when(contacts.findLockedByIdAndWorkspaceId(id, WORKSPACE)).thenReturn(Optional.empty());

        // WHEN
        Throwable thrown =
                catchThrowable(() ->
                        service.unsubscribe(
                                WORKSPACE, id, ContactUnsubscribedEvent.Source.API, null));

        // THEN
        assertThat(thrown)
                .isInstanceOfSatisfying(
                        ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    @Test
    void given_complaint_when_onEmailSuppressed_then_complainedAndUnsubscribed() {
        // GIVEN
        Contact contact = contact("ada@example.com", true, Map.of());
        when(contacts.findLockedByWorkspaceIdAndEmail(WORKSPACE, "ada@example.com"))
                .thenReturn(Optional.of(contact));

        // WHEN
        service.onEmailSuppressed(
                new EmailSuppressedEvent(
                        WORKSPACE, "ada@example.com", SuppressionReason.COMPLAINT));

        // THEN
        assertThat(contact.getStatus()).isEqualTo(ContactStatus.COMPLAINED);
        assertThat(contact.isSubscribed()).isFalse();
        verify(events)
                .publishEvent(
                        new ContactUnsubscribedEvent(
                                WORKSPACE,
                                contact.getId(),
                                ContactUnsubscribedEvent.Source.COMPLAINT));
        verify(events).publishEvent(new ContactUpdatedEvent(WORKSPACE, contact.getId()));
    }

    @Test
    void given_manualSuppression_when_onEmailSuppressed_then_statusUnchanged() {
        // GIVEN
        Contact contact = contact("ada@example.com", true, Map.of());
        when(contacts.findLockedByWorkspaceIdAndEmail(WORKSPACE, "ada@example.com"))
                .thenReturn(Optional.of(contact));

        // WHEN
        service.onEmailSuppressed(
                new EmailSuppressedEvent(WORKSPACE, "ada@example.com", SuppressionReason.MANUAL));

        // THEN
        assertThat(contact.getStatus()).isEqualTo(ContactStatus.ACTIVE);
        verify(events, never()).publishEvent(any());
    }

    @Test
    void given_bouncedContact_when_onSuppressionRemoved_then_reactivated() {
        // GIVEN
        Contact contact = contact("ada@example.com", true, Map.of());
        contact.setStatus(ContactStatus.BOUNCED);
        when(contacts.findLockedByWorkspaceIdAndEmail(WORKSPACE, "ada@example.com"))
                .thenReturn(Optional.of(contact));

        // WHEN
        service.onSuppressionRemoved(new SuppressionRemovedEvent(WORKSPACE, "ada@example.com"));

        // THEN
        assertThat(contact.getStatus()).isEqualTo(ContactStatus.ACTIVE);
    }

    @Test
    void given_knownEmail_when_resolve_then_existingWithoutCreating() {
        // GIVEN
        Contact contact = contact("ada@example.com", true, Map.of());
        when(contacts.findByWorkspaceIdAndEmail(WORKSPACE, "ada@example.com"))
                .thenReturn(Optional.of(contact));

        // WHEN
        ContactSnapshot snapshot =
                service.resolve(WORKSPACE, ContactReference.byEmail("ADA@example.com"), true);

        // THEN
        assertThat(snapshot.id()).isEqualTo(contact.getId());
        verify(creator, never()).createIsolated(any(), anyString(), any());
    }

    @Test
    void given_unknownEmail_when_resolveWithCreate_then_createdIsolated() {
        // GIVEN
        ContactSnapshot created = snapshot("ada@example.com");
        when(contacts.findByWorkspaceIdAndEmail(WORKSPACE, "ada@example.com"))
                .thenReturn(Optional.empty());
        when(creator.createIsolated(WORKSPACE, "ada@example.com", null))
                .thenReturn(Optional.of(created));

        // WHEN
        ContactSnapshot snapshot =
                service.resolve(WORKSPACE, ContactReference.byEmail("ada@example.com"), true);

        // THEN
        assertThat(snapshot).isEqualTo(created);
    }

    @Test
    void given_unknownEmail_when_resolve_then_lookupTransactionEndsBeforeCreation() {
        // GIVEN
        when(contacts.findByWorkspaceIdAndEmail(WORKSPACE, "ada@example.com"))
                .thenReturn(Optional.empty());
        when(creator.createIsolated(WORKSPACE, "ada@example.com", null))
                .thenReturn(Optional.of(snapshot("ada@example.com")));

        // WHEN
        service.resolve(WORKSPACE, ContactReference.byEmail("ada@example.com"), true);

        // THEN
        InOrder order = inOrder(transactions, creator);
        order.verify(transactions).commit(any());
        order.verify(creator).createIsolated(WORKSPACE, "ada@example.com", null);
    }

    @Test
    void given_lostCreationRace_when_resolve_then_winnersContactReturned() {
        // GIVEN
        Contact winner = contact("ada@example.com", true, Map.of());
        when(contacts.findByWorkspaceIdAndEmail(WORKSPACE, "ada@example.com"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winner));
        when(creator.createIsolated(WORKSPACE, "ada@example.com", null))
                .thenReturn(Optional.empty());

        // WHEN
        ContactSnapshot snapshot =
                service.resolve(WORKSPACE, ContactReference.byEmail("ada@example.com"), true);

        // THEN
        assertThat(snapshot.id()).isEqualTo(winner.getId());
    }

    @Test
    void given_unknownEmailWithoutCreate_when_resolve_then_notFound() {
        // GIVEN
        when(contacts.findByWorkspaceIdAndEmail(WORKSPACE, "ada@example.com"))
                .thenReturn(Optional.empty());

        // WHEN
        Throwable thrown =
                catchThrowable(() ->
                        service.resolve(
                                WORKSPACE, ContactReference.byEmail("ada@example.com"), false));

        // THEN
        assertThat(thrown).isInstanceOf(ApiException.class).hasMessageContaining("Contact");
    }

    @Test
    void given_emailContactWithoutExternalId_when_resolveWithBoth_then_linked() {
        // GIVEN
        Contact contact = contact("ada@example.com", true, Map.of());
        when(contacts.findByWorkspaceIdAndExternalId(WORKSPACE, "u1")).thenReturn(Optional.empty());
        when(contacts.findByWorkspaceIdAndEmail(WORKSPACE, "ada@example.com"))
                .thenReturn(Optional.of(contact));

        // WHEN
        ContactSnapshot snapshot =
                service.resolve(
                        WORKSPACE, new ContactReference(null, "ada@example.com", "u1"), true);

        // THEN
        assertThat(snapshot.externalId()).isEqualTo("u1");
        verify(events).publishEvent(new ContactUpdatedEvent(WORKSPACE, contact.getId()));
    }

    @Test
    void given_emailContactWithOtherExternalId_when_resolveWithBoth_then_conflict() {
        // GIVEN
        Contact contact = contact("ada@example.com", true, Map.of());
        contact.setExternalId("other");
        when(contacts.findByWorkspaceIdAndExternalId(WORKSPACE, "u1")).thenReturn(Optional.empty());
        when(contacts.findByWorkspaceIdAndEmail(WORKSPACE, "ada@example.com"))
                .thenReturn(Optional.of(contact));

        // WHEN
        Throwable thrown =
                catchThrowable(() ->
                        service.resolve(
                                WORKSPACE,
                                new ContactReference(null, "ada@example.com", "u1"),
                                true));

        // THEN
        assertThat(thrown)
                .isInstanceOfSatisfying(
                        ApiException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.CONFLICT));
    }

    @Test
    void given_externalIdOnly_when_resolveWithCreate_then_notFoundBecauseEmailIsRequired() {
        // GIVEN
        when(contacts.findByWorkspaceIdAndExternalId(WORKSPACE, "u1")).thenReturn(Optional.empty());

        // WHEN
        Throwable thrown =
                catchThrowable(() ->
                        service.resolve(WORKSPACE, ContactReference.byExternalId("u1"), true));

        // THEN
        assertThat(thrown).isInstanceOf(ApiException.class);
        verify(creator, never()).createIsolated(any(), any(), any());
    }

    @Test
    void given_emailChangeToSuppressedAddress_when_update_then_statusRecomputed() {
        // GIVEN
        Contact contact = contact("ada@example.com", true, Map.of());
        lock(contact);
        when(contacts.existsByWorkspaceIdAndEmailAndIdNot(
                        WORKSPACE, "new@example.com", contact.getId()))
                .thenReturn(false);
        when(suppressions.activeReason(WORKSPACE, "new@example.com"))
                .thenReturn(Optional.of(SuppressionReason.HARD_BOUNCE));

        // WHEN
        service.update(
                WORKSPACE,
                contact.getId(),
                new UpdateContactRequest("New@Example.com", null, null, null),
                ContactUnsubscribedEvent.Source.API);

        // THEN
        assertThat(contact.getEmail()).isEqualTo("new@example.com");
        assertThat(contact.getStatus()).isEqualTo(ContactStatus.BOUNCED);
    }

    @Test
    void given_takenExternalId_when_update_then_conflict() {
        // GIVEN
        Contact contact = contact("ada@example.com", true, Map.of());
        lock(contact);
        when(contacts.existsByWorkspaceIdAndExternalIdAndIdNot(WORKSPACE, "u1", contact.getId()))
                .thenReturn(true);

        // WHEN
        Throwable thrown =
                catchThrowable(() ->
                        service.update(
                                WORKSPACE,
                                contact.getId(),
                                new UpdateContactRequest(null, "u1", null, null),
                                ContactUnsubscribedEvent.Source.API));

        // THEN
        assertThat(thrown).isInstanceOf(ApiException.class).hasMessageContaining("externalId");
    }

    @Test
    void given_contacts_when_scan_then_firstOrNextBatchRequested() {
        // GIVEN
        ContactSnapshot contact = snapshot("ada@example.com");
        UUID after = UUID.randomUUID();
        when(contacts.scanFirst(WORKSPACE, Limit.of(10))).thenReturn(List.of(contact));
        when(contacts.scanAfter(WORKSPACE, after, Limit.of(10))).thenReturn(List.of());

        // WHEN
        List<ContactSnapshot> first = service.scan(WORKSPACE, null, 10);
        List<ContactSnapshot> next = service.scan(WORKSPACE, after, 10);

        // THEN
        assertThat(first).extracting(ContactSnapshot::email).containsExactly("ada@example.com");
        assertThat(next).isEmpty();
    }

    @Test
    void given_snapshot_when_variables_then_contactVariablesWithoutNulls() {
        // GIVEN
        ContactSnapshot snapshot = snapshot("ada@example.com");

        // WHEN
        Map<String, Object> variables = service.variables(snapshot);

        // THEN
        assertThat(variables)
                .containsEntry("email", "ada@example.com")
                .containsEntry("subscribed", true)
                .containsEntry("status", "ACTIVE")
                .containsEntry("id", snapshot.id().toString())
                .doesNotContainKey("externalId");
    }

    @Test
    void given_emailAddress_when_markBouncedAndComplained_then_suppressed() {
        // WHEN
        service.markBounced(WORKSPACE, "ada@example.com");
        service.markComplained(WORKSPACE, "bob@example.com");

        // THEN
        verify(suppressions)
                .suppress(eq(WORKSPACE), eq("ada@example.com"), eq(SuppressionReason.HARD_BOUNCE));
        verify(suppressions)
                .suppress(eq(WORKSPACE), eq("bob@example.com"), eq(SuppressionReason.COMPLAINT));
    }

    private void lock(Contact contact) {
        when(contacts.findLockedByIdAndWorkspaceId(contact.getId(), WORKSPACE))
                .thenReturn(Optional.of(contact));
    }

    private static Contact contact(
            String email, boolean subscribed, Map<String, Object> attributes) {
        Contact contact =
                new Contact(
                        WORKSPACE,
                        email,
                        null,
                        attributes,
                        subscribed,
                        subscribed ? ContactStatus.ACTIVE : ContactStatus.UNSUBSCRIBED);
        ReflectionTestUtils.setField(contact, "id", UUID.randomUUID());

        return contact;
    }

    private static ContactSnapshot snapshot(String email) {
        return new ContactSnapshot(
                UUID.randomUUID(),
                WORKSPACE,
                email,
                null,
                true,
                ContactStatus.ACTIVE,
                Map.of(),
                NOW,
                NOW);
    }
}
