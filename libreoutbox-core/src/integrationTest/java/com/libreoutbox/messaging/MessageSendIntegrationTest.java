// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import jakarta.mail.internet.MimeMessage;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.web.servlet.ResultActions;

class MessageSendIntegrationTest extends MessagingTestBase {

    @Test
    void given_publishedTemplate_when_sendAndDeliver_then_emailArrivesAndMessageIsSent()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        contact(owner, "ada@example.com", true);

        // WHEN
        ResultActions result = send(owner, "welcome", "ada@example.com");
        UUID id = Bodies.id(result);
        deliverAll();

        // THEN
        result.andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("QUEUED"));
        MimeMessage[] received = received();
        assertThat(received).hasSize(1);
        assertThat(received[0].getSubject()).isEqualTo("Welcome, Ada!");
        assertThat(html(received[0])).contains("order A-17");
        assertThat(received[0].getHeader("Message-ID")[0]).isEqualTo("<" + id + "@example.com>");
        assertThat(received[0].getHeader("List-Unsubscribe")).isNull();
        mvc.perform(owner.get("/api/v1/messages/{id}", id))
                .andExpect(jsonPath("$.status").value("SENT"))
                .andExpect(jsonPath("$.attempts").value(1))
                .andExpect(jsonPath("$.deliveryAttempts[0].outcome").value("SENT"))
                .andExpect(jsonPath("$.html").doesNotExist())
                .andExpect(jsonPath("$.text").doesNotExist())
                .andExpect(jsonPath("$.links").doesNotExist())
                .andExpect(jsonPath("$.subject").value("Welcome, Ada!"))
                .andExpect(jsonPath("$.recipient").value("ada@example.com"))
                .andExpect(jsonPath("$.origin").value("API"))
                .andExpect(jsonPath("$.providerMessageId").value("<" + id + "@example.com>"))
                .andExpect(jsonPath("$.events[0].type").value("QUEUED"))
                .andExpect(jsonPath("$.events[1].type").value("SENT"));
        mvc.perform(owner.get("/api/v1/events?name=email.sent"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].data.messageId").value(id.toString()));
    }

    @Test
    void given_unknownEmail_when_send_then_contactIsCreated() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);

        // WHEN
        ResultActions result = send(owner, "welcome", "New@Example.com");

        // THEN
        result.andExpect(status().isAccepted());
        mvc.perform(owner.get("/api/v1/contacts?q=new@example.com"))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void given_marketingTemplate_when_deliver_then_listUnsubscribeHeadersAndTrackingAreAdded()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        newsTemplate(owner);
        contact(owner, "ada@example.com", true);

        // WHEN
        sendOk(owner, "news", "ada@example.com");
        deliverAll();

        // THEN
        MimeMessage email = received()[0];
        String body = html(email);
        assertThat(email.getHeader("List-Unsubscribe")[0])
                .matches("<http://localhost:3000/api/u/[A-Za-z0-9_-]{43}>");
        assertThat(email.getHeader("List-Unsubscribe-Post")[0])
                .isEqualTo("List-Unsubscribe=One-Click");
        assertThat(body)
                .containsPattern("href=\"http://localhost:3000/api/t/c/[A-Za-z0-9_-]{43}/0\"");
        assertThat(body).contains("http://localhost:3000/api/t/o/");
        assertThat(body).contains("mailto:help@example.com");
        assertThat(body).doesNotContain("https://example.com/offer");
        assertThat(body).contains("href=\"http://localhost:3000/api/u/");
    }

    @Test
    void given_sameIdempotencyKeyAndBody_when_sendTwice_then_originalMessageIsReturned()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        String body = idempotentBody("A-17");
        UUID first =
                Bodies.id(
                        mvc.perform(owner.post("/api/v1/messages").content(body))
                                .andExpect(status().isAccepted()));

        // WHEN
        ResultActions second = mvc.perform(owner.post("/api/v1/messages").content(body));

        // THEN
        second.andExpect(status().isAccepted()).andExpect(jsonPath("$.id").value(first.toString()));
        mvc.perform(owner.get("/api/v1/messages")).andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void given_sameIdempotencyKeyAndDifferentBody_when_send_then_conflict() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        mvc.perform(owner.post("/api/v1/messages").content(idempotentBody("A-17")))
                .andExpect(status().isAccepted());

        // WHEN
        ResultActions result =
                mvc.perform(owner.post("/api/v1/messages").content(idempotentBody("B-18")));

        // THEN
        result.andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONFLICT"));
    }

    @Test
    void given_concurrentRequestsWithSameKey_when_send_then_oneMessageIsStored() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        contact(owner, "ada@example.com", true);
        String body = idempotentBody("A-17");
        List<Callable<String>> requests = new ArrayList<>();

        for (int index = 0; index < 6; index++) {
            requests.add(() ->
                    Bodies.read(mvc.perform(owner.post("/api/v1/messages").content(body)))
                            .get("id")
                            .toString());
        }

        // WHEN
        Set<String> ids = new HashSet<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(6)) {
            for (Future<String> future : executor.invokeAll(requests)) {
                ids.add(future.get());
            }
        }

        // THEN
        assertThat(ids).hasSize(1);
        mvc.perform(owner.get("/api/v1/messages")).andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void given_noCounterRowYet_when_concurrentFirstSends_then_allAcceptedAndCounted()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        List<Callable<Integer>> requests = new ArrayList<>();

        for (int index = 0; index < 8; index++) {
            String email = "user" + index + "@example.com";
            contact(owner, email, true);
            requests.add(() -> send(owner, "welcome", email).andReturn().getResponse().getStatus());
        }

        // WHEN
        List<Integer> statuses = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(8)) {
            for (Future<Integer> future : executor.invokeAll(requests)) {
                statuses.add(future.get());
            }
        }

        // THEN
        assertThat(statuses).containsOnly(202);
        assertThat(jdbc.queryForObject("select count(*) from libreoutbox.messages", Long.class))
                .isEqualTo(8);
        deliverAll();
        assertThat(
                        jdbc.queryForObject(
                                "select sum(sent) from libreoutbox.message_daily_counters",
                                Long.class))
                .isEqualTo(8);
    }

    @Test
    void given_suppressedAddress_when_send_then_acceptedAsSuppressedAndNeverSent()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        mvc.perform(
                        owner.post("/api/v1/suppressions")
                                .content(
                                        Bodies.json(
                                                "email", "ada@example.com", "reason", "MANUAL")))
                .andExpect(status().isCreated());

        // WHEN
        ResultActions result = send(owner, "welcome", "ada@example.com");
        UUID id = Bodies.id(result);
        deliverAll();

        // THEN
        result.andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("SUPPRESSED"));
        assertThat(received()).isEmpty();
        mvc.perform(owner.get("/api/v1/messages/{id}", id))
                .andExpect(jsonPath("$.errorCode").value("SUPPRESSED_ADDRESS"))
                .andExpect(jsonPath("$.events[0].type").value("SUPPRESSED"));
    }

    @Test
    void given_unsubscribedContact_when_sendMarketing_then_suppressed() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        newsTemplate(owner);
        contact(owner, "ada@example.com", false);

        // WHEN
        ResultActions result = send(owner, "news", "ada@example.com");

        // THEN
        result.andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("SUPPRESSED"));
        mvc.perform(owner.get("/api/v1/messages/{id}", Bodies.id(result)))
                .andExpect(jsonPath("$.errorCode").value("UNSUBSCRIBED"));
    }

    @Test
    void given_unsubscribedContact_when_sendTransactional_then_queuedAndSent() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        contact(owner, "ada@example.com", false);

        // WHEN
        ResultActions result = send(owner, "welcome", "ada@example.com");
        deliverAll();

        // THEN
        result.andExpect(jsonPath("$.status").value("QUEUED"));
        assertThat(received()).hasSize(1);
    }

    @Test
    void given_missingTemplateOrProvider_when_send_then_preconditionFailed() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        template(owner, "draft", "TRANSACTIONAL", "Draft", "<p>Draft</p>");
        welcomeTemplate(owner);

        // WHEN
        ResultActions noProvider = send(owner, "welcome", "ada@example.com");
        smtpProvider(owner);
        ResultActions unknown = send(owner, "missing", "ada@example.com");
        ResultActions unpublished = send(owner, "draft", "ada@example.com");

        // THEN
        noProvider
                .andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.error.message").value(containsString("provider")));
        unknown.andExpect(status().isPreconditionFailed())
                .andExpect(jsonPath("$.error.code").value("PRECONDITION_FAILED"));
        unpublished.andExpect(status().isPreconditionFailed());
        mvc.perform(owner.get("/api/v1/messages")).andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void given_contactId_when_send_then_existingContactIsUsedAndUnknownIdIsNotFound()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        UUID contactId = contact(owner, "ada@example.com", true);

        // WHEN
        ResultActions known =
                mvc.perform(
                        owner.post("/api/v1/messages")
                                .content(
                                        Bodies.json(
                                                "template",
                                                "welcome",
                                                "to",
                                                Map.of("contactId", contactId))));
        ResultActions unknown =
                mvc.perform(
                        owner.post("/api/v1/messages")
                                .content(
                                        Bodies.json(
                                                "template",
                                                "welcome",
                                                "to",
                                                Map.of("contactId", UUID.randomUUID()))));

        // THEN
        known.andExpect(status().isAccepted());
        mvc.perform(owner.get("/api/v1/messages?contactId={id}", contactId))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].contactId").value(contactId.toString()));
        unknown.andExpect(status().isNotFound());
    }

    static List<Object[]> invalidRequests() {
        return List.of(
                new Object[] {Bodies.json("template", "welcome", "to", Map.of()), "to"},
                new Object[] {
                    Bodies.json(
                            "template",
                            "welcome",
                            "to",
                            Map.of("email", "a@example.com", "contactId", UUID.randomUUID())),
                    "to"
                },
                new Object[] {
                    Bodies.json("template", "welcome", "to", Map.of("email", "not-an-email")),
                    "to.email"
                },
                new Object[] {
                    Bodies.json("template", "Bad Key", "to", Map.of("email", "a@example.com")),
                    "template"
                },
                new Object[] {Bodies.json("template", "welcome"), "to"},
                new Object[] {
                    Bodies.json(
                            "template",
                            "welcome",
                            "to",
                            Map.of("email", "a@example.com"),
                            "idempotencyKey",
                            "has space"),
                    "idempotencyKey"
                },
                new Object[] {
                    Bodies.json(
                            "template",
                            "welcome",
                            "to",
                            Map.of("email", "a@example.com"),
                            "data",
                            Map.of("blob", "x".repeat(70_000))),
                    "data"
                });
    }

    @ParameterizedTest
    @MethodSource("invalidRequests")
    void given_invalidRequest_when_send_then_fieldError(String body, String field)
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);

        // WHEN
        ResultActions result = mvc.perform(owner.post("/api/v1/messages").content(body));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fields[0].field").value(field));
    }

    @Test
    void given_queuedMessage_when_cancel_then_cancelledAndNotSent() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        UUID id = sendOk(owner, "welcome", "ada@example.com");

        // WHEN
        ResultActions result = mvc.perform(owner.post("/api/v1/messages/{id}/cancel", id));
        deliverAll();

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.errorCode").value("CANCELLED_BY_REQUEST"));
        assertThat(received()).isEmpty();
        assertThat(eventTypes(owner, id)).containsExactly("QUEUED", "CANCELLED");
        mvc.perform(owner.post("/api/v1/messages/{id}/cancel", id))
                .andExpect(status().isConflict());
        mvc.perform(owner.post("/api/v1/messages/{id}/cancel", UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    @Test
    void given_messages_when_listWithFilters_then_onlyMatchingMessagesNewestFirst()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        UUID first = sendOk(owner, "welcome", "ada@example.com");
        UUID second = sendOk(owner, "welcome", "bob@example.com");
        mvc.perform(owner.post("/api/v1/messages/{id}/cancel", first));

        // WHEN
        ResultActions all = mvc.perform(owner.get("/api/v1/messages"));
        ResultActions cancelled = mvc.perform(owner.get("/api/v1/messages?status=CANCELLED"));
        ResultActions campaign =
                mvc.perform(owner.get("/api/v1/messages?campaignId={id}", UUID.randomUUID()));

        // THEN
        all.andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].id").value(second.toString()))
                .andExpect(jsonPath("$.items[0].html").doesNotExist());
        cancelled
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first.toString()));
        campaign.andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void given_apiKeys_when_sendAndRead_then_scopesAreEnforced() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        String sender = api.apiKey(owner, "messages:send");
        String reader = api.apiKey(owner, "messages:read");
        String body = Bodies.json("template", "welcome", "to", Map.of("email", "a@example.com"));

        // WHEN
        ResultActions sent = mvc.perform(Api.keyPost(sender, "/api/v1/messages").content(body));
        ResultActions denied = mvc.perform(Api.keyPost(reader, "/api/v1/messages").content(body));
        ResultActions listDenied = mvc.perform(Api.keyGet(sender, "/api/v1/messages"));
        ResultActions listed = mvc.perform(Api.keyGet(reader, "/api/v1/messages"));

        // THEN
        sent.andExpect(status().isAccepted());
        denied.andExpect(status().isForbidden());
        listDenied.andExpect(status().isForbidden());
        listed.andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void given_viewer_when_sendOrCancel_then_forbiddenButCanRead() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        UUID id = sendOk(owner, "welcome", "ada@example.com");
        Api.Session viewer = people.join(owner, "viewer@example.com", "VIEWER");

        // WHEN
        ResultActions sent = send(viewer, "welcome", "bob@example.com");
        ResultActions cancelled = mvc.perform(viewer.post("/api/v1/messages/{id}/cancel", id));
        ResultActions read = mvc.perform(viewer.get("/api/v1/messages/{id}", id));

        // THEN
        sent.andExpect(status().isForbidden());
        cancelled.andExpect(status().isForbidden());
        read.andExpect(status().isOk());
    }

    @Test
    void given_messageOfOtherWorkspace_when_getOrCancel_then_notFound() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        UUID id = sendOk(owner, "welcome", "ada@example.com");
        Api.Session other = owner.inWorkspace(secondWorkspace(owner));

        // WHEN
        ResultActions read = mvc.perform(other.get("/api/v1/messages/{id}", id));
        ResultActions cancelled = mvc.perform(other.post("/api/v1/messages/{id}/cancel", id));
        ResultActions listed = mvc.perform(other.get("/api/v1/messages"));

        // THEN
        read.andExpect(status().isNotFound());
        cancelled.andExpect(status().isNotFound());
        listed.andExpect(jsonPath("$.items.length()").value(0));
        assertThat(statusOf(owner, id)).isEqualTo("QUEUED");
    }

    @Test
    void given_expiredMessage_when_workerRuns_then_cancelledWithoutSubmission() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        String body = expiringBody(Instant.now().plus(Duration.ofHours(1)));
        UUID id =
                Bodies.id(
                        mvc.perform(owner.post("/api/v1/messages").content(body))
                                .andExpect(status().isAccepted()));
        jdbc.update(
                "update libreoutbox.messages set expires_at = ? where id = ?",
                Timestamp.from(Instant.now().minusSeconds(1)),
                id);

        // WHEN
        deliverAll();

        // THEN
        assertThat(received()).isEmpty();
        mvc.perform(owner.get("/api/v1/messages/{id}", id))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.errorCode").value("MESSAGE_EXPIRED"))
                .andExpect(jsonPath("$.expiresAt").isNotEmpty());
        mvc.perform(owner.post("/api/v1/messages").content(body))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").value(id.toString()));
        mvc.perform(owner.post("/api/v1/messages").content(idempotentBody("A-17")))
                .andExpect(status().isConflict());
    }

    @ParameterizedTest
    @MethodSource("pastDeadlines")
    void given_deadlineNotInFuture_when_send_then_validationFailed(Instant deadline)
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);

        // WHEN
        ResultActions result =
                mvc.perform(owner.post("/api/v1/messages").content(expiringBody(deadline)));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fields[0].field").value("expiresAt"));
        mvc.perform(owner.get("/api/v1/messages")).andExpect(jsonPath("$.items", hasSize(0)));
    }

    static List<Instant> pastDeadlines() {
        return List.of(Instant.parse("2000-01-01T00:00:00Z"), Instant.now().minusSeconds(5));
    }

    @Test
    void given_acceptedMessageWhoseDeadlinePassed_when_replayed_then_existingMessageReturned()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        Instant deadline = Instant.now().plusMillis(500);
        String body = expiringBody(deadline);
        UUID id =
                Bodies.id(
                        mvc.perform(owner.post("/api/v1/messages").content(body))
                                .andExpect(status().isAccepted()));
        Thread.sleep(Math.max(0, Duration.between(Instant.now(), deadline).toMillis() + 50));

        // WHEN
        ResultActions replay = mvc.perform(owner.post("/api/v1/messages").content(body));

        // THEN
        replay.andExpect(status().isAccepted()).andExpect(jsonPath("$.id").value(id.toString()));
        mvc.perform(owner.get("/api/v1/messages/{id}", id))
                .andExpect(jsonPath("$.expiresAt").isNotEmpty());
    }

    private static String expiringBody(Instant deadline) {
        return Bodies.json(
                "template",
                "welcome",
                "to",
                Map.of("email", "ada@example.com"),
                "data",
                Map.of("orderId", "A-17"),
                "idempotencyKey",
                "order-17",
                "expiresAt",
                deadline.toString());
    }

    private static String idempotentBody(String orderId) {
        return Bodies.json(
                "template",
                "welcome",
                "to",
                Map.of("email", "ada@example.com"),
                "data",
                Map.of("orderId", orderId),
                "idempotencyKey",
                "order-17");
    }
}
