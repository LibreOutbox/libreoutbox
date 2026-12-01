// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.smtp;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.EmailProvider;
import com.libreoutbox.provider.api.FailureKind;
import com.libreoutbox.provider.api.OutboundDestinations;
import com.libreoutbox.provider.api.OutboundDestinations.DestinationRejectedException;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.ProviderDescriptor;
import com.libreoutbox.provider.api.ProviderException;
import com.libreoutbox.provider.api.SendFailure;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.provider.api.SettingField;
import com.libreoutbox.provider.api.SettingType;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.MimeMessage;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends through an SMTP server over pooled sessions.
 *
 * <ul>
 *   <li>A batch is spread over up to {@code max-connections-per-provider} sessions sending in
 *       parallel (virtual threads); sessions stay open between batches (see {@link
 *       SmtpTransportPool}).
 *   <li>STARTTLS is required (not opportunistic) for {@link SmtpSecurity#STARTTLS}; {@link
 *       SmtpSecurity#TLS} uses implicit TLS. Server certificates and host names are verified.
 *   <li>The host is checked with the host's {@link OutboundDestinations} policy once per batch,
 *       immediately before connecting. The JVM caches the lookup, so connections use the checked
 *       addresses; a residual DNS rebinding window exists only if the cache entry expires in
 *       between (seconds).
 *   <li>A failure to open a session fails the rest of the batch with the same reason instead of
 *       connecting once per email.
 * </ul>
 */
public class SmtpEmailProvider implements EmailProvider, AutoCloseable {
    public static final String TYPE = "SMTP";

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailProvider.class);

    private static final ProviderDescriptor DESCRIPTOR =
            new ProviderDescriptor(
                    TYPE,
                    "SMTP server",
                    List.of(
                            SettingField.builder(SmtpSettings.HOST, "Host", SettingType.HOSTNAME)
                                    .required()
                                    .maxLength(253)
                                    .build(),
                            SettingField.builder(SmtpSettings.PORT, "Port", SettingType.INTEGER)
                                    .required()
                                    .range(1, 65535)
                                    .build(),
                            SettingField.builder(
                                            SmtpSettings.SECURITY, "Security", SettingType.ENUM)
                                    .required()
                                    .allowedValues(
                                            Arrays.stream(SmtpSecurity.values())
                                                    .map(Enum::name)
                                                    .toList())
                                    .build(),
                            SettingField.builder(
                                            SmtpSettings.USERNAME, "User name", SettingType.STRING)
                                    .maxLength(320)
                                    .build(),
                            SettingField.builder(
                                            SmtpSettings.PASSWORD, "Password", SettingType.STRING)
                                    .secret()
                                    .maxLength(512)
                                    .build()),
                    100,
                    false,
                    false,
                    false);

    private final OutboundDestinations destinations;
    private final SmtpProviderProperties properties;
    private final SmtpTransportPool pool;

    public SmtpEmailProvider(OutboundDestinations destinations, SmtpProviderProperties properties) {
        this(destinations, properties, Clock.systemUTC());
    }

    SmtpEmailProvider(
            OutboundDestinations destinations, SmtpProviderProperties properties, Clock clock) {
        this.destinations = destinations;
        this.properties = properties;
        this.pool = new SmtpTransportPool(properties, clock);
    }

    @Override
    public ProviderDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public List<SendResult> send(EmailConnection connection, List<OutboundEmail> emails) {
        if (emails.isEmpty()) {
            return List.of();
        }

        SmtpSettings settings = SmtpSettings.of(connection).orElse(null);
        SendFailure rejected =
                settings == null
                        ? SmtpFailures.failure(SmtpFailures.CONFIGURATION_INVALID)
                        : checkDestination(settings.host());

        if (rejected != null) {
            return emails.stream().map(email -> SendResult.failed(rejected)).toList();
        }

        return sendAll(connection, settings, emails);
    }

    private SendFailure checkDestination(String host) {
        try {
            destinations.requireAllowed(host);

            return null;
        } catch (DestinationRejectedException exception) {
            return SmtpFailures.failure(
                    exception.unresolvable()
                            ? SmtpFailures.CONNECTION_FAILED
                            : SmtpFailures.DESTINATION_FORBIDDEN);
        }
    }

    private List<SendResult> sendAll(
            EmailConnection connection, SmtpSettings settings, List<OutboundEmail> emails) {
        Batch batch = new Batch(connection, settings, emails);
        int workers = Math.min(properties.maxConnectionsPerProvider(), emails.size());

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int worker = 0; worker < workers; worker++) {
                executor.execute(() -> work(batch));
            }
        }

        return Arrays.asList(batch.results);
    }

    /** Sends emails of the batch until none is left. */
    private void work(Batch batch) {
        int index;

        while ((index = batch.next.getAndIncrement()) < batch.emails.size()) {
            SendFailure batchFailure = batch.failure.get();
            batch.results[index] =
                    batchFailure != null
                            ? SendResult.failed(batchFailure)
                            : sendSafely(batch, batch.emails.get(index));
        }
    }

    /** Sends one email; an unexpected failure fails only that email, never the result slot. */
    private SendResult sendSafely(Batch batch, OutboundEmail email) {
        try {
            return sendOne(batch, email);
        } catch (RuntimeException exception) {
            log.warn("Unexpected SMTP failure: {}", exception.getClass().getName());

            return SendResult.failed(SmtpFailures.failure(SmtpFailures.SEND_FAILED));
        }
    }

    private SendResult sendOne(Batch batch, OutboundEmail email) {
        SmtpTransportPool.Lease lease;

        try {
            lease =
                    pool.borrow(
                            batch.key, batch.session, session -> connect(session, batch.settings));
        } catch (MessagingException exception) {
            return failBatch(batch, SmtpFailures.classify(exception), exception);
        } catch (SmtpTransportPool.BusyException exception) {
            return SendResult.failed(SmtpFailures.failure(SmtpFailures.TIMEOUT));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            return SendResult.failed(SmtpFailures.failure(SmtpFailures.SEND_FAILED));
        }

        return transmit(lease, email);
    }

    private SendResult transmit(SmtpTransportPool.Lease lease, OutboundEmail email) {
        boolean healthy = true;

        try {
            MimeMessage message = SmtpMessages.build(lease.session(), email);
            lease.transport().sendMessage(message, message.getAllRecipients());

            return SendResult.accepted(message.getMessageID());
        } catch (ProviderException exception) {
            return SendResult.failed(exception.failure());
        } catch (MessagingException exception) {
            SendFailure failure = SmtpFailures.classify(exception);
            // A rejected recipient leaves the session usable; anything else may have broken it.
            healthy = failure.kind() == FailureKind.RECIPIENT_REJECTED;
            log.debug(
                    "SMTP submission failed with {}: {}",
                    failure.code(),
                    exception.getClass().getName());

            return SendResult.failed(failure);
        } catch (RuntimeException exception) {
            healthy = false;
            log.warn("Unexpected SMTP failure: {}", exception.getClass().getName());

            return SendResult.failed(SmtpFailures.failure(SmtpFailures.SEND_FAILED));
        } finally {
            pool.release(lease, healthy);
        }
    }

    private SendResult failBatch(Batch batch, SendFailure failure, Exception cause) {
        batch.failure.compareAndSet(null, failure);
        log.debug(
                "SMTP session could not be opened: {}: {}",
                failure.code(),
                cause.getClass().getName());

        return SendResult.failed(failure);
    }

    private static Transport connect(Session session, SmtpSettings settings)
            throws MessagingException {
        Transport transport = session.getTransport("smtp");

        if (settings.authenticated()) {
            transport.connect(
                    settings.host(),
                    settings.port(),
                    settings.username(),
                    Objects.requireNonNullElse(settings.password(), ""));
        } else {
            transport.connect(settings.host(), settings.port(), null, null);
        }

        return transport;
    }

    private Session session(SmtpSettings settings) {
        Properties mail = new Properties();
        boolean startTls = settings.security() == SmtpSecurity.STARTTLS;
        mail.setProperty("mail.smtp.auth", Boolean.toString(settings.authenticated()));
        mail.setProperty("mail.smtp.connectiontimeout", millis(properties.connectTimeout()));
        mail.setProperty("mail.smtp.timeout", millis(properties.readTimeout()));
        mail.setProperty("mail.smtp.writetimeout", millis(properties.readTimeout()));
        mail.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        mail.setProperty(
                "mail.smtp.ssl.enable", Boolean.toString(settings.security() == SmtpSecurity.TLS));
        mail.setProperty("mail.smtp.starttls.enable", Boolean.toString(startTls));
        mail.setProperty("mail.smtp.starttls.required", Boolean.toString(startTls));
        mail.setProperty("mail.mime.charset", "UTF-8");

        return Session.getInstance(mail);
    }

    private static String millis(Duration duration) {
        return Long.toString(Math.clamp(duration.toMillis(), 1, Integer.MAX_VALUE));
    }

    /** Idle sessions currently open (for tests and diagnostics). */
    int idleSessions() {
        return pool.idleSessions();
    }

    @Override
    public void close() {
        pool.close();
    }

    /** The shared state of one batch send. */
    private final class Batch {
        private final List<OutboundEmail> emails;
        private final SendResult[] results;
        private final AtomicInteger next = new AtomicInteger();
        private final AtomicReference<SendFailure> failure = new AtomicReference<>();
        private final SmtpTransportPool.Key key;
        private final SmtpSettings settings;
        private final Session session;

        private Batch(
                EmailConnection connection, SmtpSettings settings, List<OutboundEmail> emails) {
            this.emails = emails;
            this.results = new SendResult[emails.size()];
            this.key = new SmtpTransportPool.Key(connection.id(), settings.hashCode());
            this.settings = settings;
            this.session = session(settings);
        }
    }
}
