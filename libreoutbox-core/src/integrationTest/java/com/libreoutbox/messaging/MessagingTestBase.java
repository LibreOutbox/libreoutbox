// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import com.libreoutbox.common.json.Json;
import com.libreoutbox.messaging.service.DeliveryWorker;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import com.libreoutbox.support.IntegrationTest;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeMessage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** Shared fixtures of the messaging integration tests: an SMTP server, templates and sending. */
abstract class MessagingTestBase extends IntegrationTest {
    @RegisterExtension
    static final GreenMailExtension SMTP =
            new GreenMailExtension(ServerSetupTest.SMTP.dynamicPort());

    static final String MARKETING_HTML =
            "<p>Hi {{default contact.attributes.firstName \"\"}}</p>"
                    + "<p><a href=\"https://example.com/offer?id=7&amp;utm=mail\">Offer</a>"
                    + " <a href=\"mailto:help@example.com\">Help</a>"
                    + " <a href=\"{{unsubscribeUrl}}\">Unsubscribe</a></p>";

    @Autowired protected DeliveryWorker worker;
    @Autowired protected JdbcTemplate jdbc;

    /** An SMTP provider to the test server, made the workspace default. */
    protected String smtpProvider(Api.Session owner) throws Exception {
        return smtpProvider(owner, SMTP.getSmtp().getPort());
    }

    protected String smtpProvider(Api.Session owner, int port) throws Exception {
        String body =
                mvc.perform(
                                owner.post("/api/v1/providers")
                                        .content(
                                                Json.write(
                                                        Map.of(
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
                                                                        port,
                                                                        "security",
                                                                        "NONE")))))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        return (String) Json.readMap(body).get("id");
    }

    /** A console provider (logs instead of sending), made the workspace default when first. */
    protected String consoleProvider(Api.Session owner) throws Exception {
        return (String)
                Json.readMap(
                                mvc.perform(
                                                owner.post("/api/v1/providers")
                                                        .content(
                                                                Json.write(
                                                                        Map.of(
                                                                                "name",
                                                                                "Console",
                                                                                "type",
                                                                                "CONSOLE",
                                                                                "fromEmail",
                                                                                "hello@example.com"))))
                                        .andExpect(status().isCreated())
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .get("id");
    }

    /** A published transactional template "welcome". */
    protected String welcomeTemplate(Api.Session owner) throws Exception {
        return publishedTemplate(
                owner,
                "welcome",
                "TRANSACTIONAL",
                "Welcome, {{default contact.attributes.firstName \"\"}}!",
                "<p>Hi {{default contact.attributes.firstName \"\"}}, order {{default data.orderId \"\"}}</p>");
    }

    /** A published marketing template "news" with a tracked link, a mailto link and unsubscribe. */
    protected String newsTemplate(Api.Session owner) throws Exception {
        return publishedTemplate(owner, "news", "MARKETING", "News for you", MARKETING_HTML);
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
        Map<String, Object> request = new HashMap<>();
        request.put("key", key);
        request.put("name", key);
        request.put("category", category);
        request.put("subject", subject);
        request.put("html", html);
        String body =
                mvc.perform(owner.post("/api/v1/templates").content(Json.write(request)))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        return (String) Json.readMap(body).get("id");
    }

    /** Sends a template to an email address and returns the response. */
    protected ResultActions send(Api.Session session, String template, String email)
            throws Exception {
        return mvc.perform(
                session.post("/api/v1/messages")
                        .content(
                                Bodies.json(
                                        "template",
                                        template,
                                        "to",
                                        Map.of("email", email),
                                        "data",
                                        Map.of("orderId", "A-17"))));
    }

    protected UUID sendOk(Api.Session session, String template, String email) throws Exception {
        return Bodies.id(send(session, template, email).andExpect(status().isAccepted()));
    }

    /** Creates or updates a contact with a first name. */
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

    protected Map<String, Object> message(Api.Session session, UUID id) throws Exception {
        return Bodies.read(
                mvc.perform(session.get("/api/v1/messages/{id}", id)).andExpect(status().isOk()));
    }

    protected String statusOf(Api.Session session, UUID id) throws Exception {
        return (String) message(session, id).get("status");
    }

    @SuppressWarnings("unchecked")
    protected List<String> eventTypes(Api.Session session, UUID id) throws Exception {
        List<Map<String, Object>> events =
                (List<Map<String, Object>>) message(session, id).get("events");

        return events.stream().map(event -> (String) event.get("type")).toList();
    }

    /** Runs the delivery worker until the queue has nothing due. */
    protected void deliverAll() {
        while (worker.processQueueOnce() > 0) {
            // keep going
        }
    }

    /** The decoded HTML part of a received email. */
    protected static String html(MimeMessage message) throws Exception {
        return htmlPart(message);
    }

    private static String htmlPart(Part part) throws Exception {
        if (part.isMimeType("text/html")) {
            return (String) part.getContent();
        }

        if (part.getContent() instanceof Multipart multipart) {
            for (int index = 0; index < multipart.getCount(); index++) {
                String html = htmlPart(multipart.getBodyPart(index));

                if (html != null) {
                    return html;
                }
            }
        }

        return null;
    }

    protected MimeMessage[] received() {
        return SMTP.getReceivedMessages();
    }

    protected UUID secondWorkspace(Api.Session owner) throws Exception {
        return Bodies.id(
                mvc.perform(owner.post("/api/v1/workspaces").content(Bodies.json("name", "Other")))
                        .andExpect(status().isCreated()));
    }
}
