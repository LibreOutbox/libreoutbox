// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.console;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.EmailProvider;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.ProviderDescriptor;
import com.libreoutbox.provider.api.SendResult;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Local development provider: logs that an email would have been sent. Only the recipient domain,
 * the subject length and the message reference are logged, never addresses or content. It is only
 * registered when {@code libreoutbox.providers.console.enabled} is {@code true}.
 */
public class ConsoleEmailProvider implements EmailProvider {
    public static final String TYPE = "CONSOLE";

    private static final Logger log = LoggerFactory.getLogger(ConsoleEmailProvider.class);

    private static final ProviderDescriptor DESCRIPTOR =
            new ProviderDescriptor(
                    TYPE, "Console (development)", List.of(), 1000, false, false, true);

    private final AtomicLong sent = new AtomicLong();

    @Override
    public ProviderDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public List<SendResult> send(EmailConnection connection, List<OutboundEmail> emails) {
        return emails.stream().map(this::log).toList();
    }

    private SendResult log(OutboundEmail email) {
        String messageId =
                email.messageId() != null
                        ? email.messageId()
                        : "<" + UUID.randomUUID() + "@console.libreoutbox.invalid>";
        log.info(
                "Console delivery: reference={}, recipientDomain={}, subjectLength={}",
                email.reference(),
                OutboundEmail.domainOf(email.to()),
                email.subject().length());
        sent.incrementAndGet();

        return SendResult.accepted(messageId);
    }

    /** Emails logged since start (for tests). */
    public long sentCount() {
        return sent.get();
    }
}
