// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** Unsubscribes from apps that handle unsubscribe links themselves. */
class ContactUnsubscribeIntegrationTest extends MessagingTestBase {
    @Test
    void given_messageOfContact_when_unsubscribed_then_contactEventAndMessageAreLinked()
            throws Exception {
        // GIVEN
        Api.Session owner = setUp();
        UUID contactId = contact(owner, "ada@example.com", true);
        UUID messageId = sendOk(owner, "news", "ada@example.com");
        deliverAll();

        // WHEN
        unsubscribe(owner, contactId, messageId).andExpect(status().isNoContent());
        unsubscribe(owner, contactId, messageId).andExpect(status().isNoContent());

        // THEN
        expectSubscribed(owner, contactId, false);
        assertThat(eventTypes(owner, messageId)).containsOnlyOnce("UNSUBSCRIBED");
        mvc.perform(owner.get("/api/v1/events").param("name", "contact.unsubscribed"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].data.messageId").value(messageId.toString()));
        mvc.perform(owner.get("/api/v1/contacts/{id}/activity", contactId))
                .andExpect(
                        jsonPath("$.items[?(@.title == 'contact.unsubscribed')].messageId")
                                .value(hasItem(messageId.toString())));
    }

    @Test
    void given_messageOfAnotherContact_when_unsubscribed_then_onlyThatContactChanges()
            throws Exception {
        // GIVEN
        Api.Session owner = setUp();
        UUID recipient = contact(owner, "ada@example.com", true);
        UUID other = contact(owner, "bob@example.com", true);
        UUID messageId = sendOk(owner, "news", "ada@example.com");

        // WHEN
        unsubscribe(owner, other, messageId).andExpect(status().isNoContent());

        // THEN
        expectSubscribed(owner, other, false);
        expectSubscribed(owner, recipient, true);
        assertThat(eventTypes(owner, messageId)).doesNotContain("UNSUBSCRIBED");
        mvc.perform(owner.get("/api/v1/events").param("name", "contact.unsubscribed"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].data.messageId").doesNotExist());
    }

    @Test
    void given_alreadyUnsubscribedContact_when_unsubscribedWithMessage_then_messageIsStillLinked()
            throws Exception {
        // GIVEN
        Api.Session owner = setUp();
        UUID contactId = contact(owner, "ada@example.com", true);
        UUID messageId = sendOk(owner, "news", "ada@example.com");
        deliverAll();
        mvc.perform(owner.post("/api/v1/contacts/{id}/unsubscribe", contactId))
                .andExpect(status().isNoContent());
        expectSubscribed(owner, contactId, false);

        // WHEN
        unsubscribe(owner, contactId, messageId).andExpect(status().isNoContent());

        // THEN
        assertThat(eventTypes(owner, messageId)).containsOnlyOnce("UNSUBSCRIBED");
        mvc.perform(owner.get("/api/v1/events").param("name", "contact.unsubscribed"))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void given_unknownContact_when_unsubscribed_then_notFound() throws Exception {
        // GIVEN
        Api.Session owner = setUp();

        // WHEN
        ResultActions result = unsubscribe(owner, UUID.randomUUID(), UUID.randomUUID());

        // THEN
        result.andExpect(status().isNotFound());
    }

    private Api.Session setUp() throws Exception {
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        newsTemplate(owner);

        return owner;
    }

    private ResultActions unsubscribe(Api.Session session, UUID contactId, UUID messageId)
            throws Exception {
        return mvc.perform(
                session.post("/api/v1/contacts/{id}/unsubscribe", contactId)
                        .content(Bodies.json("messageId", messageId)));
    }

    private void expectSubscribed(Api.Session session, UUID contactId, boolean subscribed)
            throws Exception {
        mvc.perform(session.get("/api/v1/contacts/{id}", contactId))
                .andExpect(jsonPath("$.subscribed").value(subscribed));
    }
}
