// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.campaigns.config.CampaignProperties;
import com.libreoutbox.campaigns.entity.Campaign;
import com.libreoutbox.campaigns.entity.CampaignRecipient;
import com.libreoutbox.campaigns.model.CampaignPauseReason;
import com.libreoutbox.campaigns.model.CampaignRef;
import com.libreoutbox.campaigns.model.CampaignStatus;
import com.libreoutbox.campaigns.model.RecipientSkipReason;
import com.libreoutbox.campaigns.model.RecipientStatus;
import com.libreoutbox.campaigns.policy.DispatchRejectionPolicy;
import com.libreoutbox.campaigns.repository.CampaignRecipientRepository;
import com.libreoutbox.campaigns.repository.CampaignRepository;
import com.libreoutbox.messaging.model.EnqueueOutcome;
import com.libreoutbox.messaging.model.EnqueueResult;
import com.libreoutbox.messaging.model.MessageRejectedException;
import com.libreoutbox.messaging.model.MessageRejectedException.Reason;
import com.libreoutbox.messaging.model.MessageStatus;
import com.libreoutbox.messaging.service.MessageService;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.model.TemplateSummary;
import com.libreoutbox.templates.service.TemplateRenderingService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

class CampaignSenderTest {
    static final UUID WORKSPACE = UUID.fromString("0190a000-0000-7000-8000-000000000001");
    static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");

    private final CampaignRepository campaigns = mock(CampaignRepository.class);
    private final CampaignRecipientRepository recipients = mock(CampaignRecipientRepository.class);
    private final TemplateRenderingService templates = mock(TemplateRenderingService.class);
    private final MessageService messages = mock(MessageService.class);
    private final AuditService audit = mock(AuditService.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private CampaignSender sender;
    private Campaign campaign;
    private CampaignRef ref;

    @BeforeEach
    void setUp() {
        sender =
                new CampaignSender(
                        campaigns,
                        recipients,
                        templates,
                        messages,
                        audit,
                        properties(),
                        clock,
                        mock(PlatformTransactionManager.class));
        campaign = sendingCampaign();
        ref =
                new CampaignRef(
                        WORKSPACE, campaign.getId(), NOW.plusSeconds(120), NOW.plusSeconds(60));
        when(campaigns.findByIdAndWorkspaceId(campaign.getId(), WORKSPACE))
                .thenReturn(Optional.of(campaign));
        when(campaigns.findLockedByIdAndWorkspaceId(campaign.getId(), WORKSPACE))
                .thenReturn(Optional.of(campaign));
        when(templates.find(WORKSPACE, campaign.getTemplateId()))
                .thenReturn(
                        Optional.of(
                                new TemplateSummary(
                                        campaign.getTemplateId(),
                                        "renamed",
                                        "News",
                                        TemplateCategory.MARKETING,
                                        UUID.randomUUID(),
                                        1,
                                        TemplateCategory.MARKETING)));
    }

    @Test
    void given_pendingRecipients_when_send_then_queuedSuppressedAndRenamedKeyFollowed() {
        // GIVEN
        CampaignRecipient queued = pending(UUID.randomUUID());
        CampaignRecipient suppressed = pending(UUID.randomUUID());
        CampaignRecipient erased = pending(null);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(messages.enqueueBatch(anyList()))
                .thenReturn(
                        List.of(
                                accepted(first, MessageStatus.QUEUED),
                                accepted(second, MessageStatus.SUPPRESSED)));
        batch(queued, suppressed, erased);

        // WHEN
        sender.send(ref);

        // THEN
        assertThat(campaign.getTemplateKey()).isEqualTo("renamed");
        assertThat(queued.getStatus()).isEqualTo(RecipientStatus.QUEUED);
        assertThat(queued.getMessageId()).isEqualTo(first);
        assertThat(queued.getQueuedAt()).isEqualTo(NOW);
        assertThat(suppressed.getSkipReason()).isEqualTo(RecipientSkipReason.SUPPRESSED);
        assertThat(suppressed.getMessageId()).isEqualTo(second);
        assertThat(erased.getSkipReason()).isEqualTo(RecipientSkipReason.CONTACT_ERASED);
    }

    @Test
    void given_perRecipientRejection_when_send_then_recipientSkippedAndDispatchContinues() {
        // GIVEN
        CampaignRecipient broken = pending(UUID.randomUUID());
        CampaignRecipient next = pending(UUID.randomUUID());
        when(messages.enqueueBatch(anyList()))
                .thenReturn(
                        List.of(
                                rejected(Reason.CONTACT_NOT_FOUND),
                                accepted(UUID.randomUUID(), MessageStatus.QUEUED)));
        batch(broken, next);

        // WHEN
        sender.send(ref);

        // THEN
        assertThat(broken.getStatus()).isEqualTo(RecipientStatus.SKIPPED);
        assertThat(broken.getSkipReason())
                .isEqualTo(DispatchRejectionPolicy.skipReason(Reason.CONTACT_NOT_FOUND));
        assertThat(next.getStatus()).isEqualTo(RecipientStatus.QUEUED);
    }

    @Test
    void given_campaignWideRejection_when_send_then_campaignPausesAndBatchStops() {
        // GIVEN
        CampaignRecipient first = pending(UUID.randomUUID());
        CampaignRecipient second = pending(UUID.randomUUID());
        when(messages.enqueueBatch(anyList()))
                .thenReturn(
                        List.of(
                                rejected(Reason.USAGE_LIMIT_REACHED),
                                rejected(Reason.USAGE_LIMIT_REACHED)));
        batch(first, second);

        // WHEN
        sender.send(ref);

        // THEN
        assertThat(campaign.getStatus()).isEqualTo(CampaignStatus.PAUSED);
        assertThat(campaign.getPauseReason()).isEqualTo(CampaignPauseReason.USAGE_LIMIT_REACHED);
        assertThat(first.getStatus()).isEqualTo(RecipientStatus.PENDING);
        assertThat(second.getStatus()).isEqualTo(RecipientStatus.PENDING);
        verify(audit).record(eq(WORKSPACE), eq("campaign.auto_paused"), anyString(), any());
    }

    @Test
    void given_exhaustedPacingWindow_when_send_then_nothingIsDispatched() {
        // GIVEN
        when(recipients.countByWorkspaceIdAndCampaignIdAndQueuedAtGreaterThanEqual(
                        WORKSPACE, campaign.getId(), NOW.minus(Duration.ofMinutes(1))))
                .thenReturn(60L);

        // WHEN
        sender.send(ref);

        // THEN
        verify(messages, never()).enqueueBatch(anyList());
    }

    @Test
    void given_campaignPausedMeanwhile_when_send_then_stopsBeforeEnqueue() {
        // GIVEN
        CampaignRecipient recipient = pending(UUID.randomUUID());
        batch(recipient);
        Campaign paused = sendingCampaign();
        paused.pause(CampaignPauseReason.MANUAL);
        when(campaigns.findLockedByIdAndWorkspaceId(campaign.getId(), WORKSPACE))
                .thenReturn(Optional.of(paused));

        // WHEN
        sender.send(ref);

        // THEN
        verify(messages, never()).enqueueBatch(anyList());
        assertThat(recipient.getStatus()).isEqualTo(RecipientStatus.PENDING);
    }

    @Test
    void given_fullBatches_when_send_then_dispatchesBatchesUntilFewerArePending() {
        // GIVEN
        campaign.limitSendsPerMinute(2);
        CampaignRecipient first = pending(UUID.randomUUID());
        CampaignRecipient second = pending(UUID.randomUUID());
        CampaignRecipient third = pending(UUID.randomUUID());
        when(recipients.findByWorkspaceIdAndCampaignIdAndStatusOrderByIdAsc(
                        eq(WORKSPACE), eq(campaign.getId()), eq(RecipientStatus.PENDING), any()))
                .thenReturn(List.of(first, second))
                .thenReturn(List.of(third));
        when(recipients.findAllById(anyList()))
                .thenReturn(List.of(first, second))
                .thenReturn(List.of(third));
        when(messages.enqueueBatch(anyList()))
                .thenReturn(
                        List.of(
                                accepted(UUID.randomUUID(), MessageStatus.QUEUED),
                                accepted(UUID.randomUUID(), MessageStatus.QUEUED)))
                .thenReturn(List.of(accepted(UUID.randomUUID(), MessageStatus.QUEUED)));

        // WHEN
        sender.send(ref);

        // THEN
        verify(messages, times(2)).enqueueBatch(anyList());
        assertThat(third.getStatus()).isEqualTo(RecipientStatus.QUEUED);
    }

    @Test
    void given_expiredWorkWindow_when_send_then_nothingIsDispatched() {
        // GIVEN
        batch(pending(UUID.randomUUID()));
        CampaignRef late = new CampaignRef(WORKSPACE, campaign.getId(), NOW, NOW);

        // WHEN
        sender.send(late);

        // THEN
        verify(messages, never()).enqueueBatch(anyList());
    }

    private void batch(CampaignRecipient... pending) {
        when(recipients.findByWorkspaceIdAndCampaignIdAndStatusOrderByIdAsc(
                        eq(WORKSPACE), eq(campaign.getId()), eq(RecipientStatus.PENDING), any()))
                .thenReturn(List.of(pending));

        when(recipients.findAllById(anyList())).thenReturn(List.of(pending));
    }

    private static EnqueueOutcome accepted(UUID messageId, MessageStatus status) {
        return new EnqueueOutcome.Accepted(new EnqueueResult(messageId, status, false));
    }

    private static EnqueueOutcome rejected(Reason reason) {
        return new EnqueueOutcome.Rejected(new MessageRejectedException(reason, "rejected"));
    }

    private CampaignRecipient pending(UUID contactId) {
        CampaignRecipient recipient = new CampaignRecipient(WORKSPACE, campaign.getId(), contactId);
        ReflectionTestUtils.setField(recipient, "id", UUID.randomUUID());

        return recipient;
    }

    static Campaign sendingCampaign() {
        Campaign campaign = new Campaign(WORKSPACE, "November", UUID.randomUUID());
        ReflectionTestUtils.setField(campaign, "id", UUID.randomUUID());
        campaign.useTemplate(UUID.randomUUID(), "news");
        campaign.limitSendsPerMinute(60);
        campaign.launch(UUID.randomUUID(), "news", Map.of(), 3, NOW, NOW);

        return campaign;
    }

    static CampaignProperties properties() {
        return new CampaignProperties(
                Duration.ofSeconds(5),
                10,
                Duration.ofMinutes(2),
                500,
                20,
                200,
                60,
                0.05,
                0.003,
                100);
    }
}
