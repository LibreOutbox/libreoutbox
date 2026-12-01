// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.service;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.campaigns.config.CampaignProperties;
import com.libreoutbox.campaigns.entity.Campaign;
import com.libreoutbox.campaigns.entity.CampaignRecipient;
import com.libreoutbox.campaigns.model.CampaignPauseReason;
import com.libreoutbox.campaigns.model.CampaignRef;
import com.libreoutbox.campaigns.model.CampaignStatus;
import com.libreoutbox.campaigns.model.DispatchOutcome;
import com.libreoutbox.campaigns.model.RecipientSkipReason;
import com.libreoutbox.campaigns.model.RecipientStatus;
import com.libreoutbox.campaigns.policy.CampaignPacingPolicy;
import com.libreoutbox.campaigns.policy.DispatchRejectionPolicy;
import com.libreoutbox.campaigns.repository.CampaignRecipientRepository;
import com.libreoutbox.campaigns.repository.CampaignRepository;
import com.libreoutbox.messaging.model.EnqueueOutcome;
import com.libreoutbox.messaging.model.MessageRejectedException;
import com.libreoutbox.messaging.model.MessageStatus;
import com.libreoutbox.messaging.service.MessageService;
import com.libreoutbox.templates.model.TemplateSummary;
import com.libreoutbox.templates.service.TemplateRenderingService;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Turns pending recipients into bulk-priority messages as fast as pacing allows, one batch (up to
 * {@code libreoutbox.campaigns.send-batch-size}) per transaction under the campaign lock:
 * per-contact problems skip the recipient, campaign-wide problems pause the campaign.
 */
@Slf4j
@Component
public class CampaignSender {
    private static final Duration PACING_WINDOW = Duration.ofMinutes(1);

    private final CampaignRepository campaigns;
    private final CampaignRecipientRepository recipients;
    private final TemplateRenderingService templates;
    private final MessageService messages;
    private final AuditService audit;
    private final CampaignProperties properties;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public CampaignSender(
            CampaignRepository campaigns,
            CampaignRecipientRepository recipients,
            TemplateRenderingService templates,
            MessageService messages,
            AuditService audit,
            CampaignProperties properties,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.campaigns = campaigns;
        this.recipients = recipients;
        this.templates = templates;
        this.messages = messages;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * The recipients to dispatch now, the template key to send them and how many were asked for
     * (fewer means nothing else is pending within the pacing budget).
     */
    private record Batch(String templateKey, List<UUID> recipientIds, int limit) {
        static final Batch EMPTY = new Batch(null, List.of(), 0);
    }

    /**
     * Dispatches batches until the pacing budget or the pending recipients are used up, the
     * campaign stops, or the claim's work window ends. Each batch is its own transaction. (One
     * batch per dispatcher cycle capped a campaign at {@code send-batch-size} per {@code
     * dispatch-interval}, 40 per second by default.)
     */
    public void send(CampaignRef ref) {
        while (true) {
            Batch batch = transaction.execute(tx -> nextBatch(ref));

            if (batch.recipientIds().isEmpty() || !clock.instant().isBefore(ref.workUntil())) {
                return;
            }

            boolean continuing =
                    Boolean.TRUE.equals(transaction.execute(tx -> dispatch(ref, batch)));

            if (!continuing || batch.recipientIds().size() < batch.limit()) {
                return;
            }
        }
    }

    private Batch nextBatch(CampaignRef ref) {
        Campaign campaign =
                campaigns.findByIdAndWorkspaceId(ref.campaignId(), ref.workspaceId()).orElse(null);

        if (campaign == null || campaign.getStatus() != CampaignStatus.SENDING) {
            return Batch.EMPTY;
        }

        long queuedLastMinute =
                recipients.countByWorkspaceIdAndCampaignIdAndQueuedAtGreaterThanEqual(
                        ref.workspaceId(), ref.campaignId(), clock.instant().minus(PACING_WINDOW));
        int budget =
                CampaignPacingPolicy.budget(
                        campaign.getMaxSendsPerMinute(),
                        queuedLastMinute,
                        properties.sendBatchSize());

        if (budget == 0) {
            return Batch.EMPTY;
        }

        List<UUID> pending =
                recipients
                        .findByWorkspaceIdAndCampaignIdAndStatusOrderByIdAsc(
                                ref.workspaceId(),
                                ref.campaignId(),
                                RecipientStatus.PENDING,
                                Limit.of(budget))
                        .stream()
                        .map(CampaignRecipient::getId)
                        .toList();

        return new Batch(currentTemplateKey(campaign), pending, budget);
    }

    /** Follows a renamed template; a deleted one fails the enqueue and pauses the campaign. */
    private String currentTemplateKey(Campaign campaign) {
        return templates
                .find(campaign.getWorkspaceId(), campaign.getTemplateId())
                .map(TemplateSummary::key)
                .orElse(campaign.getTemplateKey());
    }

    /**
     * Enqueues a batch of recipients in one transaction under the campaign lock (batched fan-out: a
     * fixed number of queries per batch instead of several per recipient). A pause or cancel takes
     * effect before the next batch. Per-contact rejections skip the recipient; campaign-wide ones
     * (template, provider, allowance) pause the campaign.
     *
     * @return whether the campaign may continue with another batch
     */
    private boolean dispatch(CampaignRef ref, Batch batch) {
        Campaign campaign = lock(ref);

        if (campaign == null || campaign.getStatus() != CampaignStatus.SENDING) {
            return false;
        }

        if (!batch.templateKey().equals(campaign.getTemplateKey())) {
            campaign.refreshTemplateKey(batch.templateKey());
        }

        List<CampaignRecipient> sendable = new ArrayList<>();

        for (CampaignRecipient recipient : recipients.findAllById(batch.recipientIds())) {
            boolean pending =
                    recipient.getWorkspaceId().equals(ref.workspaceId())
                            && recipient.getStatus() == RecipientStatus.PENDING;

            if (pending && recipient.getContactId() == null) {
                recipient.skip(RecipientSkipReason.CONTACT_ERASED, null);
            } else if (pending) {
                sendable.add(recipient);
            }
        }

        List<EnqueueOutcome> outcomes =
                messages.enqueueBatch(
                        sendable.stream()
                                .map(recipient ->
                                        CampaignMessageFactory.recipient(
                                                campaign,
                                                batch.templateKey(),
                                                recipient.getContactId()))
                                .toList());

        for (int index = 0; index < sendable.size(); index++) {
            if (apply(ref, sendable.get(index), outcomes.get(index)) == DispatchOutcome.STOP) {
                return false;
            }
        }

        return true;
    }

    private DispatchOutcome apply(
            CampaignRef ref, CampaignRecipient recipient, EnqueueOutcome outcome) {
        return switch (outcome) {
            case EnqueueOutcome.Accepted accepted -> {
                if (accepted.result().status() == MessageStatus.SUPPRESSED) {
                    recipient.skip(RecipientSkipReason.SUPPRESSED, accepted.result().messageId());
                } else {
                    recipient.queue(accepted.result().messageId(), clock.instant());
                }

                yield DispatchOutcome.CONTINUE;
            }
            case EnqueueOutcome.Rejected rejected ->
                    reject(ref, recipient, rejected.rejection().reason());
        };
    }

    private DispatchOutcome reject(
            CampaignRef ref, CampaignRecipient recipient, MessageRejectedException.Reason reason) {
        Optional<CampaignPauseReason> pause = DispatchRejectionPolicy.pauseReason(reason);

        if (pause.isPresent()) {
            pauseCampaign(ref, pause.get());

            return DispatchOutcome.STOP;
        }

        recipient.skip(DispatchRejectionPolicy.skipReason(reason), null);

        return DispatchOutcome.CONTINUE;
    }

    private void pauseCampaign(CampaignRef ref, CampaignPauseReason reason) {
        Campaign campaign = lock(ref);

        if (campaign != null && campaign.getStatus() == CampaignStatus.SENDING) {
            campaign.pause(reason);
            audit.record(
                    ref.workspaceId(),
                    "campaign.auto_paused",
                    CampaignService.AUDIT_TARGET,
                    ref.campaignId());
            log.info("Campaign {} paused: {}", ref.campaignId(), reason);
        }
    }

    private Campaign lock(CampaignRef ref) {
        return campaigns
                .findLockedByIdAndWorkspaceId(ref.campaignId(), ref.workspaceId())
                .orElse(null);
    }
}
