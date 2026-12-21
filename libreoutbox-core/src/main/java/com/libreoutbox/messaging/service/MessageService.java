// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.KeysetCursor;
import com.libreoutbox.common.api.KeysetPages;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.PaginationProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.contacts.model.ContactReference;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.messaging.api.dto.MessageAcceptedResponse;
import com.libreoutbox.messaging.api.dto.MessageDetailResponse;
import com.libreoutbox.messaging.api.dto.MessageRecipientRequest;
import com.libreoutbox.messaging.api.dto.MessageResponse;
import com.libreoutbox.messaging.api.dto.SendMessageRequest;
import com.libreoutbox.messaging.api.dto.TrackingOverrideRequest;
import com.libreoutbox.messaging.entity.DeliveryQueueEntry;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.mapper.MessageMapper;
import com.libreoutbox.messaging.model.CounterMetric;
import com.libreoutbox.messaging.model.DeliveryPriority;
import com.libreoutbox.messaging.model.EnqueueCommand;
import com.libreoutbox.messaging.model.EnqueueOutcome;
import com.libreoutbox.messaging.model.EnqueueResult;
import com.libreoutbox.messaging.model.MessageDeliveryState;
import com.libreoutbox.messaging.model.MessageEventType;
import com.libreoutbox.messaging.model.MessageFilter;
import com.libreoutbox.messaging.model.MessageOrigin;
import com.libreoutbox.messaging.model.MessageRejectedException;
import com.libreoutbox.messaging.model.MessageStatus;
import com.libreoutbox.messaging.model.TrackingOverride;
import com.libreoutbox.messaging.repository.DeliveryAttemptRepository;
import com.libreoutbox.messaging.repository.DeliveryQueueRepository;
import com.libreoutbox.messaging.repository.MessageEventRepository;
import com.libreoutbox.messaging.repository.MessageRepository;
import com.libreoutbox.messaging.repository.MessageSpecifications;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Outbound messages: the REST operations and the API sequences and campaigns use to send email.
 * Every method takes the workspace id and never reads or changes messages of another workspace.
 */
@Service
public class MessageService {
    /** Error code of messages cancelled through the API. */
    public static final String CANCELLED_BY_REQUEST = "CANCELLED_BY_REQUEST";

    /** Error code of a campaign's queued messages cancelled with the campaign. */
    public static final String CAMPAIGN_CANCELLED = "CAMPAIGN_CANCELLED";

    private static final String CREATED_AT = "createdAt";

    /** Event types that tell how far a sent message got. */
    private static final Set<MessageEventType> DELIVERY_FEEDBACK =
            EnumSet.of(
                    MessageEventType.DELIVERED,
                    MessageEventType.DEFERRED,
                    MessageEventType.BOUNCED,
                    MessageEventType.COMPLAINED);

    private final MessageRepository messages;
    private final DeliveryQueueRepository queue;
    private final MessageCounters counters;
    private final DeliveryAttemptRepository attempts;
    private final MessageEventRepository events;
    private final MessageEnqueuer enqueuer;
    private final MessageEventRecorder recorder;
    private final ContactService contacts;
    private final Clock clock;
    private final PaginationProperties pagination;
    private final TransactionTemplate transaction;

    public MessageService(
            MessageRepository messages,
            DeliveryQueueRepository queue,
            MessageCounters counters,
            DeliveryAttemptRepository attempts,
            MessageEventRepository events,
            MessageEnqueuer enqueuer,
            MessageEventRecorder recorder,
            ContactService contacts,
            Clock clock,
            PaginationProperties pagination,
            PlatformTransactionManager transactionManager) {
        this.messages = messages;
        this.queue = queue;
        this.counters = counters;
        this.attempts = attempts;
        this.events = events;
        this.enqueuer = enqueuer;
        this.recorder = recorder;
        this.contacts = contacts;
        this.clock = clock;
        this.pagination = pagination;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Accepts a transactional email from the REST API. The contact is created when it is identified
     * by an unknown email address. Repeating a request with the same idempotency key returns the
     * original message, also when the retries race.
     *
     * @throws ApiException {@code VALIDATION_FAILED} for an invalid recipient or a rendering
     *     failure, {@code NOT_FOUND} for an unknown contact id, {@code PRECONDITION_FAILED} for an
     *     unknown or unpublished template or a missing provider, {@code CONFLICT} when the
     *     idempotency key was used with a different request, {@code USAGE_LIMIT_REACHED} when the
     *     email allowance is exhausted
     */
    public MessageAcceptedResponse send(UUID workspaceId, SendMessageRequest request) {
        ContactSnapshot contact = contacts.resolve(workspaceId, recipient(request.to()), true);
        EnqueueCommand command =
                EnqueueCommand.builder()
                        .workspaceId(workspaceId)
                        .contactId(contact.id())
                        .templateKey(request.template())
                        .data(request.data())
                        .origin(MessageOrigin.API)
                        .priority(DeliveryPriority.STANDARD)
                        .idempotencyKey(request.idempotencyKey())
                        .providerId(request.providerId())
                        .tracking(tracking(request.tracking()))
                        .expiresAt(request.expiresAt())
                        .build();
        EnqueueResult result;

        try {
            result = transaction.execute(status -> enqueuer.enqueue(command));
        } catch (DataIntegrityViolationException exception) {
            // A concurrent request stored the same idempotency key first: answer with its message.
            result =
                    transaction.execute(
                            status -> enqueuer.existing(command).orElseThrow(() -> exception));
        }

        return new MessageAcceptedResponse(result.messageId(), result.status());
    }

    private static TrackingOverride tracking(TrackingOverrideRequest request) {
        return request == null
                ? TrackingOverride.NONE
                : new TrackingOverride(request.opens(), request.clicks());
    }

    /**
     * Accepts one templated email for a contact; used by sequences and campaigns. Joins the
     * caller's transaction, so the message is only queued when the caller commits.
     *
     * <ul>
     *   <li>The published revision of {@code templateKey} is pinned now (or the given {@code
     *       templateRevisionId}), so later template changes do not affect accepted messages; the
     *       message is rendered by the delivery worker right before it is sent.
     *   <li>A suppressed address, or a marketing template for an unsubscribed contact, stores the
     *       message as {@code SUPPRESSED} (no content, no usage consumed) and returns that status.
     *   <li>An idempotency key that was used before returns the original message ({@code duplicate
     *       = true}); concurrent first uses race on a unique constraint that fails the losing
     *       transaction, so callers should derive keys from their own unique state (such as {@code
     *       run id + step}).
     *   <li>Consumes one {@code EMAILS} unit of the {@code UsageGate} for queued messages and
     *       publishes {@code MessageAcceptedEvent} after commit.
     * </ul>
     *
     * @throws MessageRejectedException when the message cannot be accepted; see {@link
     *     MessageRejectedException.Reason} for the reasons callers can branch on
     */
    @Transactional(noRollbackFor = MessageRejectedException.class)
    public EnqueueResult enqueue(EnqueueCommand command) {
        return enqueuer.enqueue(command);
    }

    /**
     * Accepts a batch of templated emails of one workspace in one transaction with a fixed number
     * of queries (campaign fan-out). Each command behaves like {@link #enqueue}, except that
     * rejections are returned as outcomes instead of being thrown.
     *
     * @return one outcome per command, in order
     */
    @Transactional
    public List<EnqueueOutcome> enqueueBatch(List<EnqueueCommand> commands) {
        return enqueuer.enqueueBatch(commands);
    }

    /**
     * A cursor page of messages, newest first, never counted: {@code count(*)} would read every
     * message of the workspace. Each page reads at most {@code size + 1} rows in index order.
     */
    @Transactional(readOnly = true)
    public PageResponse<MessageResponse> list(
            UUID workspaceId, MessageFilter filter, CursorRequest paging) {
        int limit = paging.limit(pagination);
        Specification<Message> specification =
                MessageSpecifications.filter(workspaceId, filter)
                        .and(
                                paging.after()
                                        .map(cursor -> cursor.<Message>after(CREATED_AT))
                                        .orElse(Specification.unrestricted()));
        List<Message> found =
                messages.findBy(
                        specification,
                        query ->
                                query.sortBy(KeysetCursor.newestFirst(CREATED_AT))
                                        .limit(limit + 1)
                                        .all());

        return KeysetPages.of(
                found, limit, Message::getCreatedAt, Message::getId, MessageMapper::toResponse);
    }

    /**
     * The delivery state of each of a page of messages, in two queries (the messages, then their
     * delivery feedback events); ids of other workspaces and unknown ids are left out.
     */
    @Transactional(readOnly = true)
    public Map<UUID, MessageDeliveryState> deliveryStates(
            UUID workspaceId, Collection<UUID> messageIds) {
        if (messageIds.isEmpty()) {
            return Map.of();
        }

        Map<UUID, Set<MessageEventType>> feedback = new HashMap<>();
        events.findTypes(workspaceId, messageIds, DELIVERY_FEEDBACK)
                .forEach(row ->
                        feedback.computeIfAbsent(
                                        row.getMessageId(),
                                        id -> EnumSet.noneOf(MessageEventType.class))
                                .add(row.getType()));
        Map<UUID, MessageDeliveryState> states = new HashMap<>();

        for (Message message : messages.findByWorkspaceIdAndIdIn(workspaceId, messageIds)) {
            states.put(
                    message.getId(),
                    MessageDeliveryState.of(
                            message.getStatus(),
                            message.getFirstOpenedAt() != null,
                            message.getFirstClickedAt() != null,
                            feedback.getOrDefault(message.getId(), Set.of())));
        }

        return Collections.unmodifiableMap(states);
    }

    @Transactional(readOnly = true)
    public MessageDetailResponse get(UUID workspaceId, UUID messageId) {
        Message message = require(workspaceId, messageId);

        return new MessageDetailResponse(
                MessageMapper.toResponse(message),
                attempts
                        .findByWorkspaceIdAndMessageIdOrderByAttemptNumberAsc(
                                workspaceId, messageId)
                        .stream()
                        .map(MessageMapper::toResponse)
                        .toList(),
                events
                        .findByWorkspaceIdAndMessageIdOrderByOccurredAtAsc(workspaceId, messageId)
                        .stream()
                        .map(MessageMapper::toResponse)
                        .toList());
    }

    /**
     * Cancels a queued message (also one waiting for a retry).
     *
     * @throws ApiException {@code NOT_FOUND}, or {@code CONFLICT} when the message is being sent or
     *     is final
     */
    @Transactional
    public MessageResponse cancel(UUID workspaceId, UUID messageId) {
        Message message =
                messages.findLockedByIdAndWorkspaceId(messageId, workspaceId)
                        .orElseThrow(() -> ApiException.notFound("Message"));
        Instant now = clock.instant();
        Optional<DeliveryQueueEntry> entry =
                queue.findLockedByMessageIdAndWorkspaceId(messageId, workspaceId);
        boolean beingSent =
                entry.map(held ->
                                held.getClaimToken() != null && held.getAvailableAt().isAfter(now))
                        .orElse(false);

        if (message.getStatus() != MessageStatus.QUEUED || beingSent) {
            throw ApiException.conflict("Only queued messages can be cancelled.");
        }

        entry.ifPresent(queue::delete);
        message.cancel(CANCELLED_BY_REQUEST);
        recorder.record(message, MessageEventType.CANCELLED, now);
        counters.count(workspaceId, message.getCampaignId(), CounterMetric.CANCELLED);

        return MessageMapper.toResponse(messages.saveAndFlush(message));
    }

    /**
     * Cancels every queued message of a campaign in one statement (no per-message events); messages
     * being sent right now finish normally.
     *
     * @return the number of cancelled messages
     */
    @Transactional
    public int cancelQueuedForCampaign(UUID workspaceId, UUID campaignId) {
        queue.deleteUnclaimedForCampaign(workspaceId, campaignId);
        int cancelled =
                messages.cancelQueuedForCampaign(
                        workspaceId,
                        campaignId,
                        CAMPAIGN_CANCELLED,
                        MessageStatus.QUEUED,
                        MessageStatus.CANCELLED);
        counters.add(workspaceId, campaignId, CounterMetric.CANCELLED, cancelled);

        return cancelled;
    }

    private Message require(UUID workspaceId, UUID messageId) {
        return messages.findByIdAndWorkspaceId(messageId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("Message"));
    }

    private static ContactReference recipient(MessageRecipientRequest to) {
        if ((to.email() == null) == (to.contactId() == null)) {
            throw ApiException.invalidField(
                    "to", "INVALID", "must contain exactly one of email and contactId");
        }

        return new ContactReference(to.contactId(), to.email(), null);
    }
}
