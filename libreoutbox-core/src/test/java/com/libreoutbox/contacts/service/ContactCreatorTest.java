// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.directory.WorkspaceDirectory;
import com.libreoutbox.common.directory.WorkspaceDirectory.WorkspaceInfo;
import com.libreoutbox.common.directory.WorkspaceTracking;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.links.EmailLinkTemplates;
import com.libreoutbox.contacts.entity.Contact;
import com.libreoutbox.contacts.model.ContactCreatedEvent;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.model.ContactStatus;
import com.libreoutbox.contacts.model.SuppressionReason;
import com.libreoutbox.contacts.repository.ContactRepository;
import com.libreoutbox.spi.usage.UsageGate;
import com.libreoutbox.spi.usage.UsageLimitExceededException;
import com.libreoutbox.spi.usage.UsageMeter;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

@ExtendWith(MockitoExtension.class)
class ContactCreatorTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID CONTACT = UUID.randomUUID();

    @Mock private ContactRepository contacts;
    @Mock private SuppressionService suppressions;
    @Mock private WorkspaceDirectory workspaces;
    @Mock private UsageGate usage;
    @Mock private ApplicationEventPublisher events;
    @Mock private PlatformTransactionManager transactions;
    @Mock private TransactionStatus transaction;

    private ContactCreator creator;

    @BeforeEach
    void setUp() {
        creator =
                new ContactCreator(
                        contacts,
                        suppressions,
                        workspaces,
                        usage,
                        events,
                        Clock.fixed(NOW, ZoneOffset.UTC),
                        transactions);
    }

    @Test
    void given_newAddress_when_create_then_meteredAndAnnounced() {
        // GIVEN
        workspaceExists();
        savesWithId();
        when(suppressions.activeReason(WORKSPACE, "ada@example.com")).thenReturn(Optional.empty());

        // WHEN
        Contact contact = creator.create(WORKSPACE, "ada@example.com", "u1", true, Map.of("a", 1));

        // THEN
        assertThat(contact.getStatus()).isEqualTo(ContactStatus.ACTIVE);
        assertThat(contact.getUnsubscribedAt()).isNull();
        verify(usage).consume("billing-1", UsageMeter.CONTACTS, 1, "contact:" + CONTACT);
        verify(events).publishEvent(new ContactCreatedEvent(WORKSPACE, CONTACT));
    }

    @Test
    void given_complainedAddress_when_create_then_unsubscribedAndComplained() {
        // GIVEN
        workspaceExists();
        savesWithId();
        when(suppressions.activeReason(WORKSPACE, "ada@example.com"))
                .thenReturn(Optional.of(SuppressionReason.COMPLAINT));

        // WHEN
        Contact contact = creator.create(WORKSPACE, "ada@example.com", null, true, Map.of());

        // THEN
        assertThat(contact.isSubscribed()).isFalse();
        assertThat(contact.getStatus()).isEqualTo(ContactStatus.COMPLAINED);
        assertThat(contact.getUnsubscribedAt()).isEqualTo(NOW);
    }

    @Test
    void given_exhaustedAllowance_when_create_then_usageLimitReached() {
        // GIVEN
        workspaceExists();
        savesWithId();
        when(suppressions.activeReason(WORKSPACE, "ada@example.com")).thenReturn(Optional.empty());
        doThrow(new UsageLimitExceededException("Contact limit reached."))
                .when(usage)
                .consume(any(), any(), any(Long.class), any());

        // WHEN
        Throwable thrown =
                catchThrowable(
                        () -> creator.create(WORKSPACE, "ada@example.com", null, true, Map.of()));

        // THEN
        assertThat(thrown)
                .isInstanceOfSatisfying(
                        ApiException.class,
                        exception -> {
                            assertThat(exception.code()).isEqualTo(ErrorCode.USAGE_LIMIT_REACHED);
                            assertThat(exception.getMessage()).isEqualTo("Contact limit reached.");
                        });
        verify(events, never()).publishEvent(any());
    }

    @Test
    void given_deletedWorkspace_when_create_then_notFound() {
        // GIVEN
        when(workspaces.find(WORKSPACE)).thenReturn(Optional.empty());

        // WHEN
        Throwable thrown =
                catchThrowable(
                        () -> creator.create(WORKSPACE, "ada@example.com", null, true, Map.of()));

        // THEN
        assertThat(thrown).isInstanceOf(ApiException.class);
        verify(contacts, never()).saveAndFlush(any());
    }

    @Test
    void given_newAddress_when_createIsolated_then_snapshotInOwnTransaction() {
        // GIVEN
        workspaceExists();
        savesWithId();
        when(transactions.getTransaction(any())).thenReturn(transaction);
        when(suppressions.activeReason(WORKSPACE, "ada@example.com")).thenReturn(Optional.empty());

        // WHEN
        Optional<ContactSnapshot> created =
                creator.createIsolated(WORKSPACE, "ada@example.com", null);

        // THEN
        assertThat(created).map(ContactSnapshot::id).contains(CONTACT);
        verify(transactions).commit(transaction);
    }

    @Test
    void given_concurrentCreation_when_createIsolated_then_emptyAndRolledBack() {
        // GIVEN
        workspaceExists();
        when(transactions.getTransaction(any())).thenReturn(transaction);
        when(suppressions.activeReason(WORKSPACE, "ada@example.com")).thenReturn(Optional.empty());
        when(contacts.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup"));

        // WHEN
        Optional<ContactSnapshot> created =
                creator.createIsolated(WORKSPACE, "ada@example.com", null);

        // THEN
        assertThat(created).isEmpty();
        verify(transactions).rollback(transaction);
    }

    private void workspaceExists() {
        when(workspaces.find(WORKSPACE))
                .thenReturn(
                        Optional.of(
                                new WorkspaceInfo(
                                        WORKSPACE,
                                        "Acme",
                                        "UTC",
                                        "billing-1",
                                        WorkspaceTracking.DEFAULTS,
                                        EmailLinkTemplates.NONE)));
    }

    private void savesWithId() {
        when(contacts.saveAndFlush(any()))
                .thenAnswer(invocation -> {
                    Contact contact = invocation.getArgument(0);
                    ReflectionTestUtils.setField(contact, "id", CONTACT);

                    return contact;
                });
    }
}
