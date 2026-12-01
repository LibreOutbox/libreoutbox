// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.smtp;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.provider.api.OutboundEmail;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.Test;

class SmtpMessagesTest {
    private static final Session SESSION = Session.getInstance(new Properties());

    @Test
    void given_textAndHtml_when_build_then_alternativeWithBothPartsAndHeaders() throws Exception {
        // GIVEN
        OutboundEmail email = email("Grüße", "<p>Hallo Ä</p>", "Hallo Ä", "support@example.com");

        // WHEN
        MimeMessage message = SmtpMessages.build(SESSION, email);

        // THEN
        MimeMultipart multipart = (MimeMultipart) message.getContent();
        assertThat(message.getContentType()).startsWith("multipart/alternative");
        assertThat(multipart.getCount()).isEqualTo(2);
        assertThat(multipart.getBodyPart(0).getContentType()).contains("text/plain");
        assertThat(multipart.getBodyPart(0).getContent()).isEqualTo("Hallo Ä");
        assertThat(multipart.getBodyPart(1).getContentType()).contains("text/html");
        assertThat(multipart.getBodyPart(1).getContent()).isEqualTo("<p>Hallo Ä</p>");
        assertThat(message.getSubject()).isEqualTo("Grüße");
        assertThat(message.getRecipients(Message.RecipientType.TO)[0].toString())
                .isEqualTo("ada@example.com");
        assertThat(message.getReplyTo()[0].toString()).isEqualTo("support@example.com");
        assertThat(message.getHeader("Message-ID")[0]).isEqualTo("<m-1@example.com>");
        assertThat(message.getHeader("List-Unsubscribe")[0]).isEqualTo("<https://u.example>");
    }

    @Test
    void given_htmlOnly_when_build_then_singleHtmlPartThatSerializes() throws Exception {
        // GIVEN
        OutboundEmail email = email("Hi", "<p>Hi</p>", null, null);

        // WHEN
        MimeMessage message = SmtpMessages.build(SESSION, email);
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        message.writeTo(raw);

        // THEN
        assertThat(message.getContentType()).startsWith("text/html").contains("UTF-8");
        assertThat(message.getContent()).isEqualTo("<p>Hi</p>");
        assertThat(raw.toString(StandardCharsets.UTF_8)).contains("<p>Hi</p>");
        assertThat(System.getProperty(SmtpMessages.STREAM_PROVIDER_PROPERTY))
                .isEqualTo(SmtpMessages.ANGUS_STREAM_PROVIDER);
    }

    private static OutboundEmail email(String subject, String html, String text, String replyTo) {
        return new OutboundEmail(
                "m-1",
                "hello@example.com",
                "Example",
                replyTo,
                "ada@example.com",
                subject,
                html,
                text,
                Map.of(
                        OutboundEmail.MESSAGE_ID,
                        "<m-1@example.com>",
                        OutboundEmail.LIST_UNSUBSCRIBE,
                        "<https://u.example>"));
    }
}
