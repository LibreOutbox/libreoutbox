// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.messaging.service.MessageRetention;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import java.net.ServerSocket;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class DeliveryIntegrationTest extends MessagingTestBase {
    @Autowired private MessageRetention retention;

    @Test
    void given_unreachableSmtpServer_when_deliver_then_retriedWithBackoffUntilFailed()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner, closedPort());
        welcomeTemplate(owner);
        UUID id = sendOk(owner, "welcome", "ada@example.com");

        // WHEN
        worker.processQueueOnce();
        Map<String, Object> afterFirst = message(owner, id);

        for (int attempt = 2; attempt <= 12; attempt++) {
            makeDue(id);
            worker.processQueueOnce();
        }

        // THEN
        assertThat(afterFirst.get("status")).isEqualTo("QUEUED");
        assertThat(afterFirst.get("errorCode")).isEqualTo("SMTP_CONNECTION_FAILED");
        Instant nextAttempt = Instant.parse((String) afterFirst.get("nextAttemptAt"));
        assertThat(nextAttempt)
                .isAfter(Instant.now().plusSeconds(5))
                .isBefore(Instant.now().plus(Duration.ofSeconds(30)));
        mvc.perform(owner.get("/api/v1/messages/{id}", id))
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.attempts").value(12))
                .andExpect(jsonPath("$.deliveryAttempts[0].outcome").value("RETRY"))
                .andExpect(jsonPath("$.deliveryAttempts[11].outcome").value("FAILED"))
                .andExpect(jsonPath("$.events[1].type").value("FAILED"));
        mvc.perform(owner.get("/api/v1/events?name=email.failed"))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void given_expiredLease_when_processQueue_then_messageIsRecoveredAndSent() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        UUID id = sendOk(owner, "welcome", "ada@example.com");
        // A worker claimed the message and crashed: its lease has ended.
        jdbc.update(
                "update libreoutbox.delivery_queue set claim_token = ?, attempts = 1,"
                        + " available_at = ? where message_id = ?",
                UUID.randomUUID(),
                Timestamp.from(Instant.now().minusSeconds(60)),
                id);

        // WHEN
        worker.processQueueOnce();
        deliverAll();

        // THEN
        assertThat(received()).hasSize(1);
        mvc.perform(owner.get("/api/v1/messages/{id}", id))
                .andExpect(jsonPath("$.status").value("SENT"))
                .andExpect(jsonPath("$.attempts").value(2))
                .andExpect(jsonPath("$.deliveryAttempts[0].outcome").value("INTERRUPTED"))
                .andExpect(jsonPath("$.deliveryAttempts[0].errorCode").value("LEASE_EXPIRED"))
                .andExpect(jsonPath("$.deliveryAttempts[1].outcome").value("SENT"));
    }

    @Test
    void given_templateDeletedAfterAcceptance_when_deliver_then_failedWithTemplateDeleted()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        String templateId = welcomeTemplate(owner);
        UUID id = sendOk(owner, "welcome", "ada@example.com");
        mvc.perform(owner.delete("/api/v1/templates/{id}", templateId))
                .andExpect(status().isNoContent());

        // WHEN
        deliverAll();

        // THEN
        assertThat(received()).isEmpty();
        mvc.perform(owner.get("/api/v1/messages/{id}", id))
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.errorCode").value("TEMPLATE_DELETED"));
    }

    @Test
    void given_providerDeletedAfterAcceptance_when_deliver_then_failedWithProviderError()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String providerId = smtpProvider(owner);
        welcomeTemplate(owner);
        UUID id = sendOk(owner, "welcome", "ada@example.com");
        mvc.perform(owner.delete("/api/v1/providers/{id}", providerId))
                .andExpect(status().isNoContent());

        // WHEN
        deliverAll();

        // THEN
        mvc.perform(owner.get("/api/v1/messages/{id}", id))
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.errorCode").value("PROVIDER_UNAVAILABLE"));
    }

    @Test
    void given_contactUnsubscribedAfterAcceptance_when_deliverMarketing_then_suppressed()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        newsTemplate(owner);
        UUID contactId = contact(owner, "ada@example.com", true);
        UUID id = sendOk(owner, "news", "ada@example.com");
        mvc.perform(
                        owner.patch("/api/v1/contacts/{id}", contactId)
                                .content(Bodies.json("subscribed", false)))
                .andExpect(status().isOk());

        // WHEN
        deliverAll();

        // THEN
        assertThat(received()).isEmpty();
        mvc.perform(owner.get("/api/v1/messages/{id}", id))
                .andExpect(jsonPath("$.status").value("SUPPRESSED"))
                .andExpect(jsonPath("$.errorCode").value("UNSUBSCRIBED"));
    }

    @Test
    void given_contactErased_when_deliver_then_queuedMessageIsCancelledAndPersonalDataRemoved()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        UUID contactId = contact(owner, "ada@example.com", true);
        UUID sent = sendOk(owner, "welcome", "ada@example.com");
        deliverAll();
        UUID queued = sendOk(owner, "welcome", "ada@example.com");

        // WHEN
        mvc.perform(owner.delete("/api/v1/contacts/{id}", contactId))
                .andExpect(status().isNoContent());
        deliverAll();

        // THEN
        assertThat(received()).hasSize(1);
        mvc.perform(owner.get("/api/v1/messages/{id}", queued))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.errorCode").value("CONTACT_ERASED"))
                .andExpect(jsonPath("$.contactId").doesNotExist())
                .andExpect(jsonPath("$.recipient").doesNotExist());
        mvc.perform(owner.get("/api/v1/messages/{id}", sent))
                .andExpect(jsonPath("$.status").value("SENT"))
                .andExpect(jsonPath("$.subject").doesNotExist())
                .andExpect(jsonPath("$.events[1].type").value("SENT"));
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from libreoutbox.messages where render_data is not null",
                                Long.class))
                .isZero();
    }

    @Test
    void given_oldFinalMessages_when_clearExpiredContent_then_bodiesAreClearedAndSubjectKept()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        newsTemplate(owner);
        contact(owner, "ada@example.com", true);
        contact(owner, "bob@example.com", true);
        UUID old = sendOk(owner, "news", "ada@example.com");
        deliverAll();
        UUID recent = sendOk(owner, "news", "bob@example.com");
        deliverAll();
        jdbc.update(
                "update libreoutbox.messages set created_at = ? where id = ?",
                Timestamp.from(Instant.now().minus(Duration.ofDays(31))),
                old);

        // WHEN
        int cleared = retention.clearExpiredContent();

        // THEN
        assertThat(cleared).isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "select links from libreoutbox.messages where id = ?",
                                String.class,
                                old))
                .isNull();
        assertThat(
                        jdbc.queryForObject(
                                "select links from libreoutbox.messages where id = ?",
                                String.class,
                                recent))
                .isNotNull();
        mvc.perform(owner.get("/api/v1/messages/{id}", old))
                .andExpect(jsonPath("$.subject").value("News for you"))
                .andExpect(jsonPath("$.status").value("SENT"));
        assertThat(retention.clearExpiredContent()).isZero();
    }

    private void makeDue(UUID id) {
        Timestamp past = Timestamp.from(Instant.now().minusSeconds(1));
        jdbc.update(
                "update libreoutbox.delivery_queue set available_at = ? where message_id = ?",
                past,
                id);
        jdbc.update("update libreoutbox.delivery_lanes set next_due_at = ?", past);
    }

    private static int closedPort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
