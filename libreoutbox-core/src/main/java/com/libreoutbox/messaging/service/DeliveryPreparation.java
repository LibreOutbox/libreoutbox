// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.contacts.service.SuppressionService;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.DeliveryOutcome;
import com.libreoutbox.messaging.model.LaneBatch;
import com.libreoutbox.messaging.model.MessageStatus;
import com.libreoutbox.messaging.policy.SendConsentPolicy;
import com.libreoutbox.messaging.repository.MessageRepository;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.providers.service.ProviderResolver;
import com.libreoutbox.templates.service.TemplateRenderingService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Loads a claimed batch with a fixed number of queries (messages, contacts, suppressions,
 * templates, the provider) and decides, right before sending, which messages are still sendable.
 * Consent is checked again because the contact may have unsubscribed (or the address may have been
 * suppressed) since the message was accepted, for example while a campaign was queued.
 */
@Component
public class DeliveryPreparation {
    public static final String CONTACT_ERASED = "CONTACT_ERASED";
    public static final String TEMPLATE_DELETED = "TEMPLATE_DELETED";
    public static final String CONTENT_EXPIRED = "CONTENT_EXPIRED";
    public static final String PROVIDER_UNAVAILABLE = "PROVIDER_UNAVAILABLE";

    private final MessageRepository messages;
    private final ContactService contacts;
    private final SuppressionService suppressions;
    private final TemplateRenderingService templates;
    private final ProviderResolver providers;
    private final TransactionTemplate readOnly;
    private final int maxAttempts;

    public DeliveryPreparation(
            MessageRepository messages,
            ContactService contacts,
            SuppressionService suppressions,
            TemplateRenderingService templates,
            ProviderResolver providers,
            PlatformTransactionManager transactionManager,
            LibreOutboxProperties properties) {
        this.messages = messages;
        this.contacts = contacts;
        this.suppressions = suppressions;
        this.templates = templates;
        this.providers = providers;
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
        this.maxAttempts = properties.delivery().maxAttempts();
    }

    /** A message ready to render and send. */
    public record Ready(Message message, ContactSnapshot contact, int attempts) {}

    /**
     * The prepared batch.
     *
     * @param decided outcomes of messages that are not sent
     * @param ready the messages to render and send
     * @param provider the lane's provider, or {@code null} when it is unusable (then nothing is
     *     ready)
     */
    public record Prepared(
            List<DeliveryOutcome> decided, List<Ready> ready, EmailConnection provider) {}

    public Prepared prepare(LaneBatch batch) {
        return readOnly.execute(status -> load(batch));
    }

    private Prepared load(LaneBatch batch) {
        UUID workspaceId = batch.workspaceId();
        Map<UUID, Message> found =
                messages.findByWorkspaceIdAndIdIn(workspaceId, ids(batch)).stream()
                        .collect(Collectors.toMap(Message::getId, Function.identity()));
        Map<UUID, ContactSnapshot> contactsById =
                contacts.findAll(
                        workspaceId,
                        found.values().stream()
                                .map(Message::getContactId)
                                .filter(Objects::nonNull)
                                .collect(Collectors.toSet()));
        Set<String> suppressed =
                suppressions.suppressedAmong(
                        workspaceId,
                        found.values().stream()
                                .map(Message::getRecipient)
                                .filter(Objects::nonNull)
                                .toList());
        Optional<EmailConnection> provider = provider(batch);
        Map<UUID, Boolean> templateExists = new HashMap<>();
        List<DeliveryOutcome> decided = new ArrayList<>();
        List<Ready> ready = new ArrayList<>();

        for (LaneBatch.ClaimedEntry entry : batch.entries()) {
            Message message = found.get(entry.messageId());
            Optional<DeliveryOutcome> stop =
                    decide(
                            entry,
                            message,
                            contactsById,
                            suppressed,
                            provider.isPresent(),
                            templateExists);

            if (stop.isPresent()) {
                decided.add(stop.get());
            } else {
                ready.add(
                        new Ready(
                                message,
                                contactsById.get(message.getContactId()),
                                entry.attempts()));
            }
        }

        return new Prepared(decided, ready, provider.orElse(null));
    }

    private Optional<DeliveryOutcome> decide(
            LaneBatch.ClaimedEntry entry,
            Message message,
            Map<UUID, ContactSnapshot> contactsById,
            Set<String> suppressed,
            boolean providerUsable,
            Map<UUID, Boolean> templateExists) {
        UUID id = entry.messageId();

        if (message == null || message.getStatus().isFinal()) {
            return Optional.of(new DeliveryOutcome.Dropped(id));
        }

        if (entry.interrupted() && entry.attempts() > maxAttempts) {
            return stop(id, MessageStatus.FAILED, DeliveryClaims.LEASE_EXPIRED);
        }

        ContactSnapshot contact =
                message.getContactId() == null ? null : contactsById.get(message.getContactId());

        if (contact == null || message.getRecipient() == null) {
            return stop(id, MessageStatus.CANCELLED, CONTACT_ERASED);
        }

        Optional<String> blocked =
                SendConsentPolicy.blockingReason(
                        message.getCategory(),
                        contact,
                        suppressed.contains(message.getRecipient()));

        if (blocked.isPresent()) {
            return stop(id, MessageStatus.SUPPRESSED, blocked.get());
        }

        if (!templateExists.computeIfAbsent(
                message.getTemplateId(), templateId -> templateExists(message))) {
            return stop(id, MessageStatus.FAILED, TEMPLATE_DELETED);
        }

        if (message.getRenderData() == null || message.getTemplateRevisionId() == null) {
            return stop(id, MessageStatus.FAILED, CONTENT_EXPIRED);
        }

        return providerUsable
                ? Optional.empty()
                : stop(id, MessageStatus.FAILED, PROVIDER_UNAVAILABLE);
    }

    private boolean templateExists(Message message) {
        return message.getTemplateId() != null
                && templates.find(message.getWorkspaceId(), message.getTemplateId()).isPresent();
    }

    /**
     * The lane's provider when it is usable; checked first so nothing throws inside the
     * transaction.
     */
    private Optional<EmailConnection> provider(LaneBatch batch) {
        if (providers.route(batch.workspaceId(), batch.providerId()).isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(providers.resolve(batch.workspaceId(), batch.providerId()));
    }

    private static Optional<DeliveryOutcome> stop(UUID id, MessageStatus status, String errorCode) {
        return Optional.of(new DeliveryOutcome.Stopped(id, status, errorCode, null));
    }

    private static List<UUID> ids(LaneBatch batch) {
        return batch.entries().stream().map(LaneBatch.ClaimedEntry::messageId).toList();
    }
}
