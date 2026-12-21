// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import jakarta.mail.internet.MimeMessage;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * {@code List-Unsubscribe} on transactional emails with links that read a contact attribute: best
 * effort for transactional emails, required for marketing emails.
 */
@TestPropertySource(properties = "libreoutbox.messaging.transactional-list-unsubscribe=true")
class TransactionalListUnsubscribeIntegrationTest extends MessagingTestBase {
    private static final String LINK =
            "https://api.example.org/p/{contact.attributes.prefs}/unsubscribe?ref={token}";
    private static final Pattern WITH_TOKEN =
            Pattern.compile(
                    "^<https://api\\.example\\.org/p/prefs-42/unsubscribe\\?ref=[A-Za-z0-9_-]{43}>$");
    private static final String RECEIPT_HTML =
            "<p>Your receipt</p><p><a href=\"{{unsubscribeUrl}}\">Preferences</a></p>";

    @Test
    void given_transactionalEmailAndContactWithoutAttribute_when_delivered_then_sentWithoutHeader()
            throws Exception {
        // GIVEN
        Api.Session owner = setUp();
        contact(owner, "missing@example.com", true);

        // WHEN
        UUID id = sendOk(owner, "receipt", "missing@example.com");
        deliverAll();

        // THEN
        assertThat(statusOf(owner, id)).isEqualTo("SENT");
        MimeMessage email = received()[0];
        assertThat(email.getHeader("List-Unsubscribe")).isNull();
        assertThat(email.getHeader("List-Unsubscribe-Post")).isNull();
        assertThat(html(email)).contains("Preferences").doesNotContain("api.example.org");
    }

    @Test
    void given_transactionalEmailAndContactWithAttribute_when_delivered_then_headerHasBothValues()
            throws Exception {
        // GIVEN
        Api.Session owner = setUp();
        UUID contactId = contact(owner, "ada@example.com", true);
        withPreferences(owner, contactId);

        // WHEN
        sendOk(owner, "receipt", "ada@example.com");
        deliverAll();

        // THEN
        MimeMessage email = received()[0];
        assertThat(email.getHeader("List-Unsubscribe")[0]).matches(WITH_TOKEN);
        assertThat(email.getHeader("List-Unsubscribe-Post")[0])
                .isEqualTo("List-Unsubscribe=One-Click");
    }

    @Test
    void given_marketingEmailAndContactWithoutAttribute_when_delivered_then_failed()
            throws Exception {
        // GIVEN
        Api.Session owner = setUp();
        newsTemplate(owner);
        contact(owner, "missing@example.com", true);

        // WHEN
        UUID id = sendOk(owner, "news", "missing@example.com");
        deliverAll();

        // THEN
        assertThat(statusOf(owner, id)).isEqualTo("FAILED");
        assertThat(message(owner, id).get("errorCode")).isEqualTo("UNSUBSCRIBE_ATTRIBUTE_INVALID");
        assertThat(received()).isEmpty();
    }

    private Api.Session setUp() throws Exception {
        Api.Session owner = api.setup("owner@example.com");
        mvc.perform(
                        owner.patch("/api/v1/workspaces/{id}", owner.workspaceId())
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "links",
                                                        Map.of("oneClickUnsubscribeUrl", LINK)))))
                .andExpect(status().isOk());
        smtpProvider(owner);
        publishedTemplate(owner, "receipt", "TRANSACTIONAL", "Your receipt", RECEIPT_HTML);

        return owner;
    }

    private void withPreferences(Api.Session owner, UUID contactId) throws Exception {
        mvc.perform(
                        owner.patch("/api/v1/contacts/{id}", contactId)
                                .content(
                                        Json.write(
                                                Map.of("attributes", Map.of("prefs", "prefs-42")))))
                .andExpect(status().isOk());
    }
}
