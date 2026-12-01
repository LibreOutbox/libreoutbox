// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.messaging.model.CampaignMessageStats;
import com.libreoutbox.messaging.model.DeliveryPriority;
import com.libreoutbox.messaging.model.EnqueueCommand;
import com.libreoutbox.messaging.model.EnqueueResult;
import com.libreoutbox.messaging.model.MessageEventRecorded;
import com.libreoutbox.messaging.model.MessageEventType;
import com.libreoutbox.messaging.model.MessageOrigin;
import com.libreoutbox.messaging.model.MessageRejectedException;
import com.libreoutbox.messaging.model.MessageStatus;
import com.libreoutbox.messaging.service.MessageService;
import com.libreoutbox.messaging.service.MessageStatsService;
import com.libreoutbox.spi.events.MessageAcceptedEvent;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@RecordApplicationEvents
class MessageEnqueueIntegrationTest extends MessagingTestBase {
    @Autowired private MessageService messages;
    @Autowired private MessageStatsService stats;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private ApplicationEvents recorded;

    @Test
    void given_campaignCommand_when_enqueueAndDeliver_then_variablesRenderedAndStatsCounted()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        publishedTemplate(
                owner,
                "launch",
                "MARKETING",
                "{{default campaign.name \"\"}}",
                "<p>{{default campaign.name \"\"}}</p><a href=\"{{unsubscribeUrl}}\">Unsubscribe</a>");
        UUID ada = contact(owner, "ada@example.com", true);
        UUID bob = contact(owner, "bob@example.com", false);
        UUID campaignId = UUID.randomUUID();

        // WHEN
        EnqueueResult queued = messages.enqueue(campaign(owner, ada, campaignId));
        EnqueueResult suppressed = messages.enqueue(campaign(owner, bob, campaignId));
        deliverAll();

        // THEN
        assertThat(queued.status()).isEqualTo(MessageStatus.QUEUED);
        assertThat(suppressed.status()).isEqualTo(MessageStatus.SUPPRESSED);
        assertThat(received()[0].getSubject()).isEqualTo("Autumn launch");
        CampaignMessageStats counts = stats.campaignStats(owner.workspaceId(), campaignId);
        assertThat(counts.sent()).isEqualTo(1);
        assertThat(counts.suppressed()).isEqualTo(1);
        assertThat(counts.total()).isEqualTo(2);
        mvc.perform(owner.get("/api/v1/messages/{id}", queued.messageId()))
                .andExpect(jsonPath("$.origin").value("CAMPAIGN"))
                .andExpect(jsonPath("$.originRef").value("campaign-run"))
                .andExpect(jsonPath("$.campaignId").value(campaignId.toString()));
        assertThat(recorded.stream(MessageAcceptedEvent.class))
                .extracting(MessageAcceptedEvent::messageId)
                .containsExactly(queued.messageId());
        assertThat(recorded.stream(MessageEventRecorded.class))
                .extracting(MessageEventRecorded::type)
                .contains(MessageEventType.QUEUED, MessageEventType.SUPPRESSED);
    }

    @Test
    void given_queuedCampaignMessages_when_cancelQueuedForCampaign_then_allAreCancelled()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        newsTemplate(owner);
        UUID campaignId = UUID.randomUUID();
        messages.enqueue(news(owner, contact(owner, "ada@example.com", true), campaignId));
        messages.enqueue(news(owner, contact(owner, "bob@example.com", true), campaignId));

        // WHEN
        int cancelled = messages.cancelQueuedForCampaign(owner.workspaceId(), campaignId);
        int otherWorkspace = messages.cancelQueuedForCampaign(UUID.randomUUID(), campaignId);

        // THEN
        assertThat(cancelled).isEqualTo(2);
        assertThat(otherWorkspace).isZero();
        assertThat(stats.campaignStats(owner.workspaceId(), campaignId).cancelled()).isEqualTo(2);
    }

    @Test
    void given_pinnedRevision_when_enqueue_then_thatRevisionIsRendered() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        String templateId = welcomeTemplate(owner);
        UUID firstRevision = latestRevision(owner, templateId);
        mvc.perform(
                        owner.patch("/api/v1/templates/{id}", templateId)
                                .content(Bodies.json("subject", "Second revision")))
                .andExpect(status().isOk());
        mvc.perform(owner.post("/api/v1/templates/{id}/publish", templateId))
                .andExpect(status().isOk());
        UUID contactId = contact(owner, "ada@example.com", true);

        // WHEN
        EnqueueResult pinned =
                messages.enqueue(
                        EnqueueCommand.builder()
                                .workspaceId(owner.workspaceId())
                                .contactId(contactId)
                                .templateKey("welcome")
                                .templateRevisionId(firstRevision)
                                .origin(MessageOrigin.SEQUENCE)
                                .build());
        EnqueueResult current =
                messages.enqueue(
                        EnqueueCommand.builder()
                                .workspaceId(owner.workspaceId())
                                .contactId(contactId)
                                .templateKey("welcome")
                                .origin(MessageOrigin.SEQUENCE)
                                .build());

        deliverAll();

        // THEN
        mvc.perform(owner.get("/api/v1/messages/{id}", pinned.messageId()))
                .andExpect(jsonPath("$.subject").value("Welcome, Ada!"))
                .andExpect(jsonPath("$.templateRevisionId").value(firstRevision.toString()));
        mvc.perform(owner.get("/api/v1/messages/{id}", current.messageId()))
                .andExpect(jsonPath("$.subject").value("Second revision"));
    }

    @Test
    void given_rejectedCommands_when_enqueueInsideCallerTransaction_then_callerCanContinue()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        welcomeTemplate(owner);
        UUID contactId = contact(owner, "ada@example.com", true);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        // WHEN
        List<MessageRejectedException.Reason> reasons =
                transaction.execute(status ->
                        List.of(
                                reject(command(owner, contactId, "welcome")),
                                reject(command(owner, contactId, "missing")),
                                reject(command(owner, UUID.randomUUID(), "welcome"))));
        smtpProvider(owner);
        EnqueueResult afterwards =
                transaction.execute(
                        status -> messages.enqueue(command(owner, contactId, "welcome")));

        // THEN
        assertThat(reasons)
                .containsExactly(
                        MessageRejectedException.Reason.PROVIDER_UNAVAILABLE,
                        MessageRejectedException.Reason.TEMPLATE_UNAVAILABLE,
                        MessageRejectedException.Reason.CONTACT_NOT_FOUND);
        assertThat(afterwards.status()).isEqualTo(MessageStatus.QUEUED);
    }

    @Test
    void given_idempotencyKey_when_enqueueTwice_then_duplicateIsReported() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        UUID contactId = contact(owner, "ada@example.com", true);
        EnqueueCommand command =
                EnqueueCommand.builder()
                        .workspaceId(owner.workspaceId())
                        .contactId(contactId)
                        .templateKey("welcome")
                        .origin(MessageOrigin.SEQUENCE)
                        .originRef("run-1")
                        .idempotencyKey("run-1:welcome")
                        .build();
        EnqueueResult first = messages.enqueue(command);

        // WHEN
        EnqueueResult second = messages.enqueue(command);
        MessageRejectedException conflict =
                catchThrowableOfType(
                        MessageRejectedException.class,
                        () ->
                                messages.enqueue(
                                        EnqueueCommand.builder()
                                                .workspaceId(owner.workspaceId())
                                                .contactId(contactId)
                                                .templateKey("welcome")
                                                .origin(MessageOrigin.SEQUENCE)
                                                .originRef("run-2")
                                                .idempotencyKey("run-1:welcome")
                                                .build()));

        // THEN
        assertThat(first.duplicate()).isFalse();
        assertThat(second.duplicate()).isTrue();
        assertThat(second.messageId()).isEqualTo(first.messageId());
        assertThat(conflict.reason())
                .isEqualTo(MessageRejectedException.Reason.IDEMPOTENCY_CONFLICT);
    }

    private MessageRejectedException.Reason reject(EnqueueCommand command) {
        return catchThrowableOfType(MessageRejectedException.class, () -> messages.enqueue(command))
                .reason();
    }

    private static EnqueueCommand command(Api.Session owner, UUID contactId, String template) {
        return EnqueueCommand.builder()
                .workspaceId(owner.workspaceId())
                .contactId(contactId)
                .templateKey(template)
                .origin(MessageOrigin.SEQUENCE)
                .build();
    }

    private static EnqueueCommand campaign(Api.Session owner, UUID contactId, UUID campaignId) {
        return EnqueueCommand.builder()
                .workspaceId(owner.workspaceId())
                .contactId(contactId)
                .templateKey("launch")
                .variables(Map.of("campaign", Map.of("name", "Autumn launch")))
                .origin(MessageOrigin.CAMPAIGN)
                .originRef("campaign-run")
                .campaignId(campaignId)
                .priority(DeliveryPriority.BULK)
                .build();
    }

    private static EnqueueCommand news(Api.Session owner, UUID contactId, UUID campaignId) {
        return EnqueueCommand.builder()
                .workspaceId(owner.workspaceId())
                .contactId(contactId)
                .templateKey("news")
                .origin(MessageOrigin.CAMPAIGN)
                .campaignId(campaignId)
                .priority(DeliveryPriority.BULK)
                .build();
    }

    @SuppressWarnings("unchecked")
    private UUID latestRevision(Api.Session owner, String templateId) throws Exception {
        List<Map<String, Object>> items =
                (List<Map<String, Object>>)
                        Bodies.read(
                                        mvc.perform(
                                                owner.get(
                                                        "/api/v1/templates/{id}/revisions",
                                                        templateId)))
                                .get("items");

        return UUID.fromString((String) items.getFirst().get("id"));
    }
}
