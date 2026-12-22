// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.directory.WorkspaceDirectory;
import com.libreoutbox.common.directory.WorkspaceDirectory.WorkspaceInfo;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.contacts.model.ContactUnsubscribedEvent.Source;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.CounterMetric;
import com.libreoutbox.messaging.model.EventSource;
import com.libreoutbox.messaging.model.MessageEventType;
import com.libreoutbox.messaging.repository.MessageEventRepository;
import com.libreoutbox.messaging.repository.MessageRepository;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Unsubscribes contacts and records it on the message that prompted it: by a message's unsubscribe
 * token (the public {@code /u/**} endpoints and RFC 8058 one-click requests), by contact (the REST
 * API and MCP) or from provider feedback. The public endpoints reveal only the sending workspace's
 * name, which the recipient already knows from the email.
 */
@Service
@RequiredArgsConstructor
public class UnsubscribeService {
    private final MessageRepository messages;
    private final MessageEventRepository events;
    private final MessageEventRecorder recorder;
    private final EmailSystemEvents systemEvents;
    private final ContactService contacts;
    private final WorkspaceDirectory workspaces;
    private final MessageCounters counters;
    private final Clock clock;

    /**
     * The name of the workspace that sent the message with the token, for the confirmation page.
     */
    @Transactional(readOnly = true)
    public Optional<String> senderName(String token) {
        return find(token, false).map(this::workspaceName);
    }

    /**
     * Withdraws the marketing consent of the message's contact; repeated calls change nothing.
     * Records an {@code UNSUBSCRIBED} message event and {@code email.unsubscribed} once per
     * message; {@code contact.unsubscribed} follows from the contact change.
     *
     * @return the sending workspace's name, or empty for an unknown token
     */
    @Transactional
    public Optional<String> unsubscribe(String token) {
        Optional<Message> message = find(token, true);
        message.ifPresent(found -> unsubscribe(found, EventSource.LIBREOUTBOX, Source.UNSUBSCRIBE));

        return message.map(this::workspaceName);
    }

    /**
     * Unsubscribes a contact on behalf of an app or assistant; repeated calls change nothing.
     *
     * @param messageId the email that prompted it (the {@code {message.id}} of a custom unsubscribe
     *     link), or {@code null} when unknown. It usually comes back through a public URL, so it
     *     only counts when that contact received the message, and never prevents the unsubscribe.
     * @throws ApiException {@code NOT_FOUND} for an unknown contact
     */
    @Transactional
    public void unsubscribe(
            UUID workspaceId, UUID contactId, @Nullable UUID messageId, Source contactSource) {
        Optional<Message> message =
                Optional.ofNullable(messageId)
                        .flatMap(id -> messages.findLockedByIdAndWorkspaceId(id, workspaceId))
                        .filter(found -> contactId.equals(found.getContactId()));

        contacts.unsubscribe(
                workspaceId, contactId, contactSource, message.map(Message::getId).orElse(null));
        message.ifPresent(found -> recordOnce(found, EventSource.LIBREOUTBOX));
    }

    /**
     * Unsubscribes the contact of a locked message (link, one-click or provider feedback); the
     * message event, {@code email.unsubscribed} and the campaign counter are recorded once per
     * message.
     *
     * @param observedBy who observed the unsubscribe (the message event's source)
     * @param contactSource who withdrew the consent (the {@code contact.unsubscribed} source)
     */
    public void unsubscribe(Message message, EventSource observedBy, Source contactSource) {
        if (message.getContactId() != null
                && contacts.find(message.getWorkspaceId(), message.getContactId()).isPresent()) {
            contacts.unsubscribe(
                    message.getWorkspaceId(),
                    message.getContactId(),
                    contactSource,
                    message.getId());
        }

        recordOnce(message, observedBy);
    }

    private void recordOnce(Message message, EventSource observedBy) {
        if (!events.existsByMessageIdAndType(message.getId(), MessageEventType.UNSUBSCRIBED)) {
            recorder.record(message, MessageEventType.UNSUBSCRIBED, clock.instant(), observedBy);
            systemEvents.record(EmailSystemEvents.UNSUBSCRIBED, message);
            counters.count(
                    message.getWorkspaceId(), message.getCampaignId(), CounterMetric.UNSUBSCRIBED);
        }
    }

    private String workspaceName(Message message) {
        return workspaces.find(message.getWorkspaceId()).map(WorkspaceInfo::name).orElse("");
    }

    private Optional<Message> find(String token, boolean lock) {
        if (!MessageTokens.isWellFormed(token)) {
            return Optional.empty();
        }

        String hash = MessageTokens.hash(token);

        return lock
                ? messages.findLockedByUnsubscribeTokenHash(hash)
                : messages.findByUnsubscribeTokenHash(hash);
    }
}
