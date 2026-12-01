// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import com.libreoutbox.campaigns.service.CampaignDispatcher;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.EventSource;
import com.libreoutbox.messaging.model.MessageEventType;
import com.libreoutbox.messaging.repository.MessageRepository;
import com.libreoutbox.messaging.service.DeliveryWorker;
import com.libreoutbox.messaging.service.MessageFeedbackApplier;
import com.libreoutbox.messaging.service.TrackingService;
import com.libreoutbox.provider.api.BounceType;
import com.libreoutbox.provider.api.FeedbackType;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import com.libreoutbox.support.IntegrationTest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Shared fixtures of the campaign integration tests: SMTP, templates, audiences and campaigns. */
abstract class CampaignTestBase extends IntegrationTest {
    @RegisterExtension
    static final GreenMailExtension SMTP =
            new GreenMailExtension(ServerSetupTest.SMTP.dynamicPort());

    static final String NEWS_HTML =
            "<p>Hi {{default contact.attributes.firstName \"\"}}, {{default data.offer \"\"}} from {{default campaign.name \"\"}}</p>"
                    + "<a href=\"{{unsubscribeUrl}}\">Unsubscribe</a>";

    static final Map<String, Object> EVERYONE = Map.of();

    @Autowired protected CampaignDispatcher dispatcher;
    @Autowired protected DeliveryWorker worker;
    @Autowired protected MessageFeedbackApplier feedback;
    @Autowired protected TrackingService tracking;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired private MessageRepository messageRepository;
    @Autowired private PlatformTransactionManager transactionManager;

    /** A workspace with an SMTP default provider, the "news" template and an audience. */
    protected record Fixture(Api.Session owner, String templateId, UUID audienceId) {}

    protected Fixture fixture() throws Exception {
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        String templateId = publishedTemplate(owner, "news", "MARKETING", "News", NEWS_HTML);
        UUID audienceId = audience(owner, "everyone", EVERYONE);

        return new Fixture(owner, templateId, audienceId);
    }

    protected String smtpProvider(Api.Session owner) throws Exception {
        return (String)
                Bodies.read(
                                mvc.perform(
                                                owner.post("/api/v1/providers")
                                                        .content(
                                                                Bodies.json(
                                                                        "name",
                                                                        "Main",
                                                                        "type",
                                                                        "SMTP",
                                                                        "fromEmail",
                                                                        "hello@example.com",
                                                                        "smtp",
                                                                        Map.of(
                                                                                "host",
                                                                                "localhost",
                                                                                "port",
                                                                                SMTP.getSmtp()
                                                                                        .getPort(),
                                                                                "security",
                                                                                "NONE"))))
                                        .andExpect(status().isCreated()))
                        .get("id");
    }

    protected String publishedTemplate(
            Api.Session owner, String key, String category, String subject, String html)
            throws Exception {
        String id = template(owner, key, category, subject, html);
        mvc.perform(owner.post("/api/v1/templates/{id}/publish", id)).andExpect(status().isOk());

        return id;
    }

    protected String template(
            Api.Session owner, String key, String category, String subject, String html)
            throws Exception {
        return Bodies.id(
                        mvc.perform(
                                        owner.post("/api/v1/templates")
                                                .content(
                                                        Bodies.json(
                                                                "key",
                                                                key,
                                                                "name",
                                                                key,
                                                                "category",
                                                                category,
                                                                "subject",
                                                                subject,
                                                                "html",
                                                                html)))
                                .andExpect(status().isCreated()))
                .toString();
    }

    protected UUID audience(Api.Session owner, String key, Map<String, Object> definition)
            throws Exception {
        return Bodies.id(
                mvc.perform(
                                owner.post("/api/v1/audiences")
                                        .content(
                                                Bodies.json(
                                                        "key",
                                                        key,
                                                        "name",
                                                        key,
                                                        "definition",
                                                        definition)))
                        .andExpect(status().isCreated()));
    }

    protected UUID contact(Api.Session owner, String email, boolean subscribed) throws Exception {
        return Bodies.id(
                mvc.perform(
                                owner.post("/api/v1/contacts")
                                        .content(
                                                Bodies.json(
                                                        "email",
                                                        email,
                                                        "subscribed",
                                                        subscribed,
                                                        "attributes",
                                                        Map.of("firstName", "Ada"))))
                        .andExpect(status().isCreated()));
    }

    /** Creates subscribed contacts c0@example.com, c1@example.com, ... in this order. */
    protected List<UUID> contacts(Api.Session owner, int count) throws Exception {
        List<UUID> ids = new ArrayList<>();

        for (int index = 0; index < count; index++) {
            ids.add(contact(owner, "c" + index + "@example.com", true));
        }

        return ids;
    }

    protected ResultActions createCampaign(Api.Session session, Object... extraKeysAndValues)
            throws Exception {
        return mvc.perform(
                session.post("/api/v1/campaigns").content(Bodies.json(extraKeysAndValues)));
    }

    /** A draft campaign of the fixture's template and audience with the given extra fields. */
    protected UUID campaign(Fixture fixture, Object... extra) throws Exception {
        Object[] body = new Object[6 + extra.length];
        body[0] = "name";
        body[1] = "November";
        body[2] = "templateId";
        body[3] = fixture.templateId();
        body[4] = "audienceId";
        body[5] = fixture.audienceId();
        System.arraycopy(extra, 0, body, 6, extra.length);

        return Bodies.id(createCampaign(fixture.owner(), body).andExpect(status().isCreated()));
    }

    protected ResultActions launch(Api.Session session, UUID campaignId, long expected)
            throws Exception {
        return mvc.perform(
                session.post("/api/v1/campaigns/{id}/launch", campaignId)
                        .content(Bodies.json("expectedRecipients", expected)));
    }

    protected void launchOk(Api.Session session, UUID campaignId, long expected) throws Exception {
        launch(session, campaignId, expected).andExpect(status().isOk());
    }

    protected Map<String, Object> campaignBody(Api.Session session, UUID campaignId)
            throws Exception {
        return Bodies.read(
                mvc.perform(session.get("/api/v1/campaigns/{id}", campaignId))
                        .andExpect(status().isOk()));
    }

    protected String statusOf(Api.Session session, UUID campaignId) throws Exception {
        return (String) campaignBody(session, campaignId).get("status");
    }

    protected Map<String, Object> report(Api.Session session, UUID campaignId) throws Exception {
        return Bodies.read(
                mvc.perform(session.get("/api/v1/campaigns/{id}/report", campaignId))
                        .andExpect(status().isOk()));
    }

    protected long number(Map<String, Object> body, String field) {
        return ((Number) body.get(field)).longValue();
    }

    /** Runs the delivery worker until the queue has nothing due. */
    protected void deliverAll() {
        while (worker.processQueueOnce() > 0) {
            // keep going
        }
    }

    /**
     * Records an event of a message: opens and clicks as LibreOutbox's pixel and redirect record
     * them (campaign messages are tracked by LibreOutbox), everything else as provider feedback.
     */
    protected void recordEvent(UUID messageId, MessageEventType type, boolean automated) {
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> {
                    Message message = messageRepository.findById(messageId).orElseThrow();

                    if (type == MessageEventType.OPENED) {
                        tracking.applyOpen(
                                message, automated, Instant.now(), EventSource.LIBREOUTBOX);

                        return;
                    }

                    if (type == MessageEventType.CLICKED) {
                        tracking.applyClick(
                                message,
                                "https://example.com/offer",
                                Instant.now(),
                                EventSource.LIBREOUTBOX);

                        return;
                    }

                    feedback.apply(
                            message,
                            FeedbackType.valueOf(type.name()),
                            type == MessageEventType.BOUNCED ? BounceType.HARD : null,
                            "https://example.com/offer",
                            automated,
                            Instant.now());
                });
    }

    /** The message ids of a campaign's recipients that have one, in capture order. */
    protected List<UUID> messageIds(UUID campaignId) {
        return jdbc.queryForList(
                "select message_id from libreoutbox.campaign_recipients where campaign_id = ?"
                        + " and message_id is not null order by id",
                UUID.class,
                campaignId);
    }

    protected UUID secondWorkspace(Api.Session owner) throws Exception {
        return Bodies.id(
                mvc.perform(owner.post("/api/v1/workspaces").content(Bodies.json("name", "Other")))
                        .andExpect(status().isCreated()));
    }
}
