// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.service;

import com.libreoutbox.common.directory.WorkspaceDirectory;
import com.libreoutbox.common.directory.WorkspaceDirectory.WorkspaceInfo;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.contacts.entity.Contact;
import com.libreoutbox.contacts.mapper.ContactMapper;
import com.libreoutbox.contacts.model.ContactCreatedEvent;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.model.SuppressionReason;
import com.libreoutbox.contacts.policy.ContactStatusPolicy;
import com.libreoutbox.contacts.repository.ContactRepository;
import com.libreoutbox.spi.usage.UsageGate;
import com.libreoutbox.spi.usage.UsageLimitExceededException;
import com.libreoutbox.spi.usage.UsageMeter;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Creates contacts: derives the initial status from the suppression list, meters the contact
 * against the workspace's plan and announces it. Inputs must already be validated and normalized.
 */
@Component
public class ContactCreator {
    private final ContactRepository contacts;
    private final SuppressionService suppressions;
    private final WorkspaceDirectory workspaces;
    private final UsageGate usage;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final TransactionTemplate isolated;

    public ContactCreator(
            ContactRepository contacts,
            SuppressionService suppressions,
            WorkspaceDirectory workspaces,
            UsageGate usage,
            ApplicationEventPublisher events,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.contacts = contacts;
        this.suppressions = suppressions;
        this.workspaces = workspaces;
        this.usage = usage;
        this.events = events;
        this.clock = clock;
        this.isolated = new TransactionTemplate(transactionManager);
        this.isolated.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Creates the contact in the caller's transaction; a duplicate fails on flush. */
    public Contact create(
            UUID workspaceId,
            String email,
            String externalId,
            boolean subscribed,
            Map<String, Object> attributes) {
        String billingRef = billingRef(workspaceId);
        SuppressionReason suppression = suppressions.activeReason(workspaceId, email).orElse(null);
        boolean optedOut = ContactStatusPolicy.withdrawsConsent(suppression);
        boolean consent = subscribed && !optedOut;
        Contact contact =
                new Contact(
                        workspaceId,
                        email,
                        externalId,
                        attributes,
                        consent,
                        ContactStatusPolicy.statusFor(optedOut, suppression));

        if (optedOut) {
            contact.setUnsubscribedAt(clock.instant());
        }

        Contact saved = contacts.saveAndFlush(contact);
        consumeUsage(billingRef, saved.getId());
        events.publishEvent(new ContactCreatedEvent(workspaceId, saved.getId()));

        return saved;
    }

    /**
     * Creates a contact without marketing consent (it only receives transactional email until it
     * subscribes) in its own transaction so that losing a creation race (another request created
     * the same address first) does not poison the caller's transaction. Returns empty when the
     * contact already exists; the caller then reads the winner's row.
     */
    public Optional<ContactSnapshot> createIsolated(
            UUID workspaceId, String email, String externalId) {
        try {
            return Optional.ofNullable(
                    isolated.execute(status ->
                            ContactMapper.toSnapshot(
                                    create(workspaceId, email, externalId, false, Map.of()))));
        } catch (DataIntegrityViolationException exception) {
            return Optional.empty();
        }
    }

    private String billingRef(UUID workspaceId) {
        return workspaces
                .find(workspaceId)
                .map(WorkspaceInfo::billingRef)
                .orElseThrow(() -> ApiException.notFound("Workspace"));
    }

    private void consumeUsage(String billingRef, UUID contactId) {
        try {
            usage.consume(billingRef, UsageMeter.CONTACTS, 1, "contact:" + contactId);
        } catch (UsageLimitExceededException exception) {
            throw new ApiException(ErrorCode.USAGE_LIMIT_REACHED, exception.getMessage());
        }
    }
}
