// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.common.directory.WorkspaceDirectory;
import com.libreoutbox.common.directory.WorkspaceDirectory.WorkspaceInfo;
import com.libreoutbox.common.directory.WorkspaceTracking;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.contacts.service.SuppressionService;
import com.libreoutbox.messaging.config.MessagingProperties;
import com.libreoutbox.messaging.entity.DeliveryQueueEntry;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.CounterMetric;
import com.libreoutbox.messaging.model.EnqueueCommand;
import com.libreoutbox.messaging.model.EnqueueOutcome;
import com.libreoutbox.messaging.model.EnqueueResult;
import com.libreoutbox.messaging.model.MessageEventType;
import com.libreoutbox.messaging.model.MessageRejectedException;
import com.libreoutbox.messaging.model.MessageRejectedException.Reason;
import com.libreoutbox.messaging.model.MessageStatus;
import com.libreoutbox.messaging.policy.SendConsentPolicy;
import com.libreoutbox.messaging.policy.TrackingPolicy;
import com.libreoutbox.messaging.repository.DeliveryQueueRepository;
import com.libreoutbox.messaging.repository.MessageRepository;
import com.libreoutbox.providers.model.ProviderRoute;
import com.libreoutbox.providers.service.ProviderResolver;
import com.libreoutbox.spi.events.MessageAcceptedEvent;
import com.libreoutbox.spi.usage.UsageGate;
import com.libreoutbox.spi.usage.UsageLimitExceededException;
import com.libreoutbox.spi.usage.UsageMeter;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.model.TemplateSummary;
import com.libreoutbox.templates.service.TemplateRenderingService;
import java.time.Clock;
import java.time.Instant;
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
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Accepts messages in batches: idempotency, template, contact and provider checks, consent, usage
 * metering and storage, with a fixed number of queries per batch (campaign fan-out enqueues
 * hundreds of recipients per call). Messages are not rendered here: they store the pinned template
 * revision and their render data and are rendered by the delivery worker. A message that may not be
 * sent is stored as {@code SUPPRESSED}; a rejected one stores nothing.
 */
@Component
public class MessageEnqueuer {
    private final MessageRepository messages;
    private final DeliveryQueueRepository queue;
    private final DeliveryLanes lanes;
    private final ContactService contacts;
    private final SuppressionService suppressions;
    private final TemplateRenderingService templates;
    private final ProviderResolver providers;
    private final MessageContentBuilder contentBuilder;
    private final MessageEventRecorder events;
    private final MessageCounters counters;
    private final UsageGate usage;
    private final WorkspaceDirectory workspaces;
    private final ApplicationEventPublisher publisher;
    private final Clock clock;
    private final TrackingPolicy.InstanceSwitches trackingSwitches;

    public MessageEnqueuer(
            MessageRepository messages,
            DeliveryQueueRepository queue,
            DeliveryLanes lanes,
            ContactService contacts,
            SuppressionService suppressions,
            TemplateRenderingService templates,
            ProviderResolver providers,
            MessageContentBuilder contentBuilder,
            MessageEventRecorder events,
            MessageCounters counters,
            UsageGate usage,
            WorkspaceDirectory workspaces,
            ApplicationEventPublisher publisher,
            Clock clock,
            MessagingProperties properties) {
        this.messages = messages;
        this.queue = queue;
        this.lanes = lanes;
        this.contacts = contacts;
        this.suppressions = suppressions;
        this.templates = templates;
        this.providers = providers;
        this.contentBuilder = contentBuilder;
        this.events = events;
        this.counters = counters;
        this.usage = usage;
        this.workspaces = workspaces;
        this.publisher = publisher;
        this.clock = clock;
        this.trackingSwitches =
                new TrackingPolicy.InstanceSwitches(
                        properties.openTracking(), properties.clickTracking());
    }

    /** A message that passed every check and waits to be stored. */
    private record Candidate(Message message, ProviderRoute route, String suppressedReason) {}

    /** Lookups shared by the commands of a batch. */
    private final class Lookups {
        private final UUID workspaceId;
        private final Map<String, Optional<TemplateSummary>> templatesByKey = new HashMap<>();
        private final Map<UUID, Optional<TemplateCategory>> revisionCategories = new HashMap<>();
        private final Map<UUID, Optional<ProviderRoute>> routes = new HashMap<>();
        private final Map<UUID, ContactSnapshot> contactsById;
        private final Set<String> suppressed;
        private final Map<String, Message> existing;
        private final Optional<WorkspaceInfo> workspace;

        private Lookups(UUID workspaceId, List<EnqueueCommand> commands) {
            this.workspaceId = workspaceId;
            this.workspace = workspaces.find(workspaceId);
            this.contactsById =
                    contacts.findAll(
                            workspaceId,
                            commands.stream()
                                    .map(EnqueueCommand::contactId)
                                    .collect(Collectors.toSet()));
            this.suppressed =
                    suppressions.suppressedAmong(
                            workspaceId,
                            contactsById.values().stream()
                                    .map(ContactSnapshot::email)
                                    .filter(Objects::nonNull)
                                    .toList());
            List<String> keys =
                    commands.stream()
                            .map(EnqueueCommand::idempotencyKey)
                            .filter(Objects::nonNull)
                            .toList();
            this.existing =
                    keys.isEmpty()
                            ? Map.of()
                            : messages
                                    .findByWorkspaceIdAndIdempotencyKeyIn(workspaceId, keys)
                                    .stream()
                                    .collect(
                                            Collectors.toMap(
                                                    Message::getIdempotencyKey,
                                                    Function.identity(),
                                                    (a, b) -> a));
        }

        Optional<TemplateSummary> template(String key) {
            return templatesByKey.computeIfAbsent(key, k -> templates.findByKey(workspaceId, k));
        }

        Optional<TemplateCategory> revisionCategory(UUID revisionId) {
            return revisionCategories.computeIfAbsent(
                    revisionId, id -> templates.revisionCategory(workspaceId, id));
        }

        Optional<ProviderRoute> route(UUID providerId) {
            return routes.computeIfAbsent(providerId, id -> providers.route(workspaceId, id));
        }

        WorkspaceTracking tracking() {
            return workspace.map(WorkspaceInfo::tracking).orElse(WorkspaceTracking.DEFAULTS);
        }
    }

    /**
     * See {@code MessageService#enqueue}: accepts one message or throws its rejection. A rejection
     * does not mark the caller's transaction rollback-only (nothing has been written).
     */
    @Transactional(noRollbackFor = MessageRejectedException.class)
    public EnqueueResult enqueue(EnqueueCommand command) {
        return switch (enqueueBatch(List.of(command)).get(0)) {
            case EnqueueOutcome.Accepted accepted -> accepted.result();
            case EnqueueOutcome.Rejected rejected -> throw rejected.rejection();
        };
    }

    /**
     * Accepts a batch of messages of one workspace; one outcome per command, in order.
     *
     * @throws IllegalArgumentException when the commands belong to different workspaces
     */
    @Transactional
    public List<EnqueueOutcome> enqueueBatch(List<EnqueueCommand> commands) {
        if (commands.isEmpty()) {
            return List.of();
        }

        UUID workspaceId = commands.get(0).workspaceId();

        if (commands.stream().anyMatch(command -> !command.workspaceId().equals(workspaceId))) {
            throw new IllegalArgumentException(
                    "All commands of a batch must belong to one workspace");
        }

        Lookups lookups = new Lookups(workspaceId, commands);
        EnqueueOutcome[] outcomes = new EnqueueOutcome[commands.size()];
        Map<Integer, Candidate> candidates = new HashMap<>();

        for (int index = 0; index < commands.size(); index++) {
            int position = index;
            EnqueueCommand command = commands.get(index);

            try {
                check(command, lookups)
                        .ifPresentOrElse(
                                existing ->
                                        outcomes[position] = new EnqueueOutcome.Accepted(existing),
                                () -> candidates.put(position, candidate(command, lookups)));
            } catch (MessageRejectedException rejection) {
                outcomes[position] = new EnqueueOutcome.Rejected(rejection);
            }
        }

        store(commands, candidates, outcomes, lookups);

        return List.of(outcomes);
    }

    /**
     * The message stored earlier with the command's idempotency key, when the request matches it.
     *
     * @throws MessageRejectedException {@code IDEMPOTENCY_CONFLICT} when the key was used with a
     *     different request
     */
    @Transactional(readOnly = true, noRollbackFor = MessageRejectedException.class)
    public Optional<EnqueueResult> existing(EnqueueCommand command) {
        if (command.idempotencyKey() == null) {
            return Optional.empty();
        }

        return messages.findByWorkspaceIdAndIdempotencyKey(
                        command.workspaceId(), command.idempotencyKey())
                .map(message -> matching(message, RequestHashes.of(command)));
    }

    private Optional<EnqueueResult> check(EnqueueCommand command, Lookups lookups) {
        Message existing =
                command.idempotencyKey() == null
                        ? null
                        : lookups.existing.get(command.idempotencyKey());

        return existing == null
                ? Optional.empty()
                : Optional.of(matching(existing, RequestHashes.of(command)));
    }

    private static EnqueueResult matching(Message existing, String requestHash) {
        if (!existing.getRequestHash().equals(requestHash)) {
            throw new MessageRejectedException(
                    Reason.IDEMPOTENCY_CONFLICT,
                    "The idempotency key was already used with a different request.");
        }

        return new EnqueueResult(existing.getId(), existing.getStatus(), true);
    }

    private Candidate candidate(EnqueueCommand command, Lookups lookups) {
        requireFutureDeadline(command);
        TemplateSummary template = requireTemplate(command, lookups);
        UUID revisionId =
                command.templateRevisionId() != null
                        ? command.templateRevisionId()
                        : template.publishedRevisionId();
        TemplateCategory category = category(command, template, lookups);
        ContactSnapshot contact = lookups.contactsById.get(command.contactId());

        if (contact == null) {
            throw new MessageRejectedException(Reason.CONTACT_NOT_FOUND, "Contact was not found.");
        }

        ProviderRoute route =
                lookups.route(command.providerId())
                        .orElseThrow(() ->
                                new MessageRejectedException(
                                        Reason.PROVIDER_UNAVAILABLE,
                                        command.providerId() == null
                                                ? "The workspace has no usable default provider."
                                                : "The provider does not exist or is disabled."));
        Map<String, Object> renderData =
                contentBuilder
                        .renderData(command)
                        .orElseThrow(() ->
                                new MessageRejectedException(
                                        Reason.CONTENT_TOO_LARGE,
                                        "The message data is too large."));
        Message message = newMessage(command, contact, route.id());
        message.useTemplate(template.id(), revisionId, template.key(), category);
        TrackingPolicy.Decision tracking =
                TrackingPolicy.decide(
                        command.origin(),
                        category,
                        lookups.tracking(),
                        command.tracking(),
                        route.trackingSource(),
                        trackingSwitches);
        message.useTracking(tracking.opens(), tracking.clicks());
        message.expireAt(command.expiresAt());
        message.queue(renderData, clock.instant());
        String blocked =
                SendConsentPolicy.blockingReason(
                                category, contact, lookups.suppressed.contains(contact.email()))
                        .orElse(null);

        return new Candidate(message, route, blocked);
    }

    /**
     * Only new messages need a deadline in the future: a replay with the idempotency key of an
     * accepted message returns that message before this check, even after its deadline passed.
     */
    private void requireFutureDeadline(EnqueueCommand command) {
        if (command.expiresAt() != null && !command.expiresAt().isAfter(clock.instant())) {
            throw new MessageRejectedException(
                    Reason.EXPIRED,
                    ErrorCode.VALIDATION_FAILED.defaultMessage(),
                    List.of(
                            new FieldErrorResponse(
                                    "expiresAt", "INVALID", "must be in the future")));
        }
    }

    private static TemplateSummary requireTemplate(EnqueueCommand command, Lookups lookups) {
        Optional<TemplateSummary> template = lookups.template(command.templateKey());
        boolean usable =
                template.isPresent()
                        && (command.templateRevisionId() != null
                                || template.get().publishedRevisionId() != null);

        if (!usable) {
            throw new MessageRejectedException(
                    Reason.TEMPLATE_UNAVAILABLE,
                    "The template does not exist or has not been published.");
        }

        return template.get();
    }

    private static TemplateCategory category(
            EnqueueCommand command, TemplateSummary template, Lookups lookups) {
        if (command.templateRevisionId() == null) {
            return template.publishedCategory();
        }

        return lookups.revisionCategory(command.templateRevisionId())
                .orElseThrow(() ->
                        new MessageRejectedException(
                                Reason.TEMPLATE_UNAVAILABLE,
                                "The template revision does not exist."));
    }

    private static Message newMessage(
            EnqueueCommand command, ContactSnapshot contact, UUID providerId) {
        Message message =
                new Message(
                        command.workspaceId(),
                        contact.id(),
                        contact.email(),
                        command.origin(),
                        command.originRef(),
                        command.campaignId(),
                        providerId,
                        command.priority().rank());
        message.identify(command.idempotencyKey(), RequestHashes.of(command));

        return message;
    }

    private void store(
            List<EnqueueCommand> commands,
            Map<Integer, Candidate> candidates,
            EnqueueOutcome[] outcomes,
            Lookups lookups) {
        List<Integer> queued =
                candidates.entrySet().stream()
                        .filter(entry -> entry.getValue().suppressedReason() == null)
                        .map(Map.Entry::getKey)
                        .sorted()
                        .toList();

        if (!queued.isEmpty() && !consumeUsage(commands, queued, lookups)) {
            MessageRejectedException limit =
                    new MessageRejectedException(
                            Reason.USAGE_LIMIT_REACHED,
                            "The workspace's email allowance is used up.");
            queued.forEach(index -> {
                outcomes[index] = new EnqueueOutcome.Rejected(limit);
                candidates.remove(index);
            });
        }

        if (candidates.isEmpty()) {
            return;
        }

        Instant now = clock.instant();
        List<Message> stored = new ArrayList<>();
        candidates
                .values()
                .forEach(candidate -> {
                    if (candidate.suppressedReason() != null) {
                        candidate.message().suppress(candidate.suppressedReason());
                    }

                    stored.add(candidate.message());
                });
        messages.saveAll(stored);
        messages.flush();
        List<DeliveryQueueEntry> entries = new ArrayList<>();
        Map<UUID, ProviderRoute> wakeRoutes = new HashMap<>();

        candidates.forEach((index, candidate) -> {
            Message message = candidate.message();
            boolean suppressed = candidate.suppressedReason() != null;
            events.record(
                    message,
                    suppressed ? MessageEventType.SUPPRESSED : MessageEventType.QUEUED,
                    now);
            counters.count(
                    message.getWorkspaceId(), message.getCampaignId(), CounterMetric.ACCEPTED);

            if (suppressed) {
                counters.count(
                        message.getWorkspaceId(),
                        message.getCampaignId(),
                        CounterMetric.SUPPRESSED);
            } else {
                entries.add(
                        new DeliveryQueueEntry(
                                message.getId(),
                                message.getWorkspaceId(),
                                candidate.route().id(),
                                message.getTemplateRevisionId(),
                                message.getPriority(),
                                now));
                wakeRoutes.put(candidate.route().id(), candidate.route());
                publishAcceptedAfterCommit(message);
            }

            outcomes[index] =
                    new EnqueueOutcome.Accepted(
                            new EnqueueResult(
                                    message.getId(),
                                    suppressed ? MessageStatus.SUPPRESSED : MessageStatus.QUEUED,
                                    false));
        });
        queue.saveAll(entries);
        UUID workspaceId = commands.get(0).workspaceId();
        wakeRoutes.values().forEach(route -> lanes.wake(workspaceId, route, now));
    }

    private boolean consumeUsage(
            List<EnqueueCommand> commands, List<Integer> queued, Lookups lookups) {
        UUID workspaceId = commands.get(0).workspaceId();
        String billingRef = lookups.workspace.map(WorkspaceInfo::billingRef).orElse(null);
        EnqueueCommand first = commands.get(queued.get(0));
        String usageKey =
                queued.size() == 1 && first.idempotencyKey() != null
                        ? "message:" + workspaceId + ":" + first.idempotencyKey()
                        : "messages:" + UUID.randomUUID();

        try {
            usage.consume(billingRef, UsageMeter.EMAILS, queued.size(), usageKey);

            return true;
        } catch (UsageLimitExceededException exception) {
            return false;
        }
    }

    /** The SPI promises listeners a committed message. */
    private void publishAcceptedAfterCommit(Message message) {
        MessageAcceptedEvent event =
                new MessageAcceptedEvent(
                        message.getWorkspaceId(), message.getId(), message.getOrigin().name());

        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            publisher.publishEvent(event);

            return;
        }

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        publisher.publishEvent(event);
                    }
                });
    }
}
