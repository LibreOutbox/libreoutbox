// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.smtp;

import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.ProviderException;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Builds MIME messages: {@code multipart/alternative} with a text and an HTML part (or a single
 * HTML part), UTF-8, the given headers.
 *
 * <p>Built with the Jakarta Mail API directly, not Spring's {@code MimeMessageHelper}: the helper
 * creates a {@code MimetypesFileTypeMap} (reading {@code mime.types} files from the classpath) for
 * every message, and every MIME part looks up its {@code StreamProvider} through {@code
 * ServiceLoader}. Together they were about 40% of a delivery worker's CPU in the load test. Naming
 * the provider class in the {@code jakarta.mail.util.StreamProvider} system property (Jakarta
 * Mail's documented override, checked before {@code ServiceLoader}) reduces the lookup to a
 * loaded-class reference.
 */
final class SmtpMessages {
    static final String STREAM_PROVIDER_PROPERTY = "jakarta.mail.util.StreamProvider";
    static final String ANGUS_STREAM_PROVIDER = "org.eclipse.angus.mail.util.MailStreamProvider";

    private static final String UTF_8 = StandardCharsets.UTF_8.name();

    static {
        if (System.getProperty(STREAM_PROVIDER_PROPERTY) == null) {
            System.setProperty(STREAM_PROVIDER_PROPERTY, ANGUS_STREAM_PROVIDER);
        }
    }

    private SmtpMessages() {}

    static MimeMessage build(Session session, OutboundEmail email) throws ProviderException {
        InternetAddress recipient = recipient(email.to());
        MimeMessage message = new MessageIdPreservingMimeMessage(session);

        try {
            message.setFrom(new InternetAddress(email.fromEmail(), email.fromName(), UTF_8));
            message.setRecipient(Message.RecipientType.TO, recipient);
            message.setSubject(email.subject(), UTF_8);

            if (email.replyTo() != null) {
                message.setReplyTo(
                        new InternetAddress[] {new InternetAddress(email.replyTo(), true)});
            }

            if (email.text() == null) {
                message.setText(email.html(), UTF_8, "html");
            } else {
                message.setContent(alternative(email.text(), email.html()));
            }

            for (Map.Entry<String, String> header : email.headers().entrySet()) {
                message.setHeader(header.getKey(), header.getValue());
            }

            message.saveChanges();

            return message;
        } catch (MessagingException | UnsupportedEncodingException exception) {
            throw new ProviderException(
                    SmtpFailures.failure(SmtpFailures.INVALID_MESSAGE), exception);
        }
    }

    private static MimeMultipart alternative(String text, String html) throws MessagingException {
        MimeBodyPart textPart = new MimeBodyPart();
        textPart.setText(text, UTF_8, "plain");
        MimeBodyPart htmlPart = new MimeBodyPart();
        htmlPart.setText(html, UTF_8, "html");
        MimeMultipart multipart = new MimeMultipart("alternative");
        multipart.addBodyPart(textPart);
        multipart.addBodyPart(htmlPart);

        return multipart;
    }

    private static InternetAddress recipient(String address) throws ProviderException {
        try {
            return new InternetAddress(address, true);
        } catch (AddressException exception) {
            throw new ProviderException(
                    SmtpFailures.failure(SmtpFailures.INVALID_RECIPIENT), exception);
        }
    }

    /** Keeps a caller-supplied {@code Message-ID} instead of generating a new one. */
    private static final class MessageIdPreservingMimeMessage extends MimeMessage {
        MessageIdPreservingMimeMessage(Session session) {
            super(session);
        }

        @Override
        protected void updateMessageID() throws MessagingException {
            if (getHeader(OutboundEmail.MESSAGE_ID, null) == null) {
                super.updateMessageID();
            }
        }
    }
}
