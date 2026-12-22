// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.security.PrincipalAuthentication;
import com.libreoutbox.common.security.Role;
import com.libreoutbox.contacts.api.dto.CreateContactRequest;
import com.libreoutbox.contacts.api.dto.UpdateContactRequest;
import com.libreoutbox.contacts.model.ContactReference;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.model.ContactStatus;
import com.libreoutbox.contacts.model.ContactUnsubscribedEvent;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.contacts.service.SuppressionService;
import com.libreoutbox.messaging.service.ContactActivityService;
import com.libreoutbox.messaging.service.UnsubscribeService;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;

@ExtendWith(MockitoExtension.class)
class ContactToolsTest {
    private static final UUID WORKSPACE = UUID.randomUUID();

    @Mock private ContactService contacts;
    @Mock private SuppressionService suppressions;
    @Mock private ContactActivityService activity;
    @Mock private UnsubscribeService unsubscribes;

    private ContactTools tools;

    @BeforeEach
    void setUp() {
        tools = new ContactTools(contacts, suppressions, activity, unsubscribes);
        var principal =
                LibreOutboxPrincipal.oauthClient(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        WORKSPACE,
                        Role.EDITOR,
                        Set.of(Permission.CONTACTS_WRITE));
        SecurityContextHolder.getContext()
                .setAuthentication(new PrincipalAuthentication(principal));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void given_unknownContact_when_upsert_then_created() {
        // GIVEN
        var request = new CreateContactRequest("ada@example.com", "u-1", null, Map.of());
        when(contacts.resolve(eq(WORKSPACE), any(ContactReference.class), eq(false)))
                .thenThrow(ApiException.notFound("Contact"));

        // WHEN
        tools.upsertContact(WORKSPACE, request);

        // THEN
        verify(contacts).create(WORKSPACE, request);
    }

    @Test
    void given_existingContact_when_upsert_then_updatedWithMergedAttributes() {
        // GIVEN
        UUID id = UUID.randomUUID();
        var request =
                new CreateContactRequest("ada@example.com", "u-1", false, Map.of("plan", "pro"));
        when(contacts.resolve(eq(WORKSPACE), any(ContactReference.class), eq(false)))
                .thenReturn(snapshot(id));

        // WHEN
        tools.upsertContact(WORKSPACE, request);

        // THEN
        verify(contacts)
                .update(
                        WORKSPACE,
                        id,
                        new UpdateContactRequest(
                                "ada@example.com", "u-1", false, Map.of("plan", "pro")),
                        ContactUnsubscribedEvent.Source.MCP);
    }

    @Test
    void given_bothOrNoIdentifiers_when_findContact_then_validationFails() {
        // GIVEN
        // WHEN
        // THEN
        assertThatThrownBy(() -> tools.findContact(WORKSPACE, null, null))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> tools.findContact(WORKSPACE, "a@example.com", "u-1"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void given_message_when_contactUnsubscribed_then_messageAndMcpSourceArePassedOn() {
        // GIVEN
        UUID id = UUID.randomUUID();
        UUID messageId = UUID.randomUUID();

        // WHEN
        tools.unsubscribeContact(WORKSPACE, id, messageId);

        // THEN
        verify(unsubscribes)
                .unsubscribe(WORKSPACE, id, messageId, ContactUnsubscribedEvent.Source.MCP);
        verify(contacts).get(WORKSPACE, id);
    }

    @Test
    void given_contact_when_deleted_then_deletedObjectIsReturned() {
        // GIVEN
        UUID id = UUID.randomUUID();

        // WHEN
        var result = tools.deleteContact(WORKSPACE, id);

        // THEN
        verify(contacts).delete(WORKSPACE, id);
        assertThat(result.deleted()).isTrue();
    }

    private static ContactSnapshot snapshot(UUID id) {
        return new ContactSnapshot(
                id,
                WORKSPACE,
                "ada@example.com",
                "u-1",
                true,
                ContactStatus.ACTIVE,
                Map.of(),
                Instant.now(),
                Instant.now());
    }
}
