// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.brevo;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.EmailProvider;
import com.libreoutbox.provider.api.FeedbackHandler;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.ProviderDescriptor;
import com.libreoutbox.provider.api.SendFailure;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.provider.api.SettingField;
import com.libreoutbox.provider.api.SettingType;
import com.libreoutbox.provider.brevo.client.BrevoAddress;
import com.libreoutbox.provider.brevo.client.BrevoApi;
import com.libreoutbox.provider.brevo.client.BrevoSendRequest;
import com.libreoutbox.provider.brevo.client.BrevoSendResponse;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Sends through Brevo's transactional email API ({@code POST /v3/smtp/email}) and parses Brevo's
 * transactional webhooks.
 *
 * <ul>
 *   <li>One request per email, up to {@code libreoutbox.providers.brevo.concurrency} in flight per
 *       batch over reused HTTP connections. Brevo's {@code messageVersions} would put several
 *       recipients in one request, but versions cannot carry their own headers, and every email
 *       carries its own correlation and one-click unsubscribe headers.
 *   <li>Every request carries {@code X-Mailin-custom: libreoutbox-message-id:<reference>}, which
 *       Brevo echoes in every webhook event, and Brevo's {@code idempotencyKey} header with the
 *       same reference, so a retry after a timeout does not send twice.
 *   <li>{@code Message-ID} is not passed: Brevo does not accept standard headers and assigns its
 *       own message id, which is returned as the provider message id.
 *   <li>Brevo tracks opens and clicks itself and reports them ({@code opened}, {@code proxy_open},
 *       {@code click}), so a connection can choose the provider as its tracking source. Brevo's
 *       transactional API has no per-email switch to turn its click tracking off ({@code
 *       removeTrackingPixel} only drops the pixel, for Enterprise accounts): with LibreOutbox as
 *       the tracking source, LibreOutbox ignores Brevo's opens and clicks, and Brevo's own tracking
 *       should be turned off in the Brevo account to avoid a second pixel and double redirects.
 * </ul>
 */
public class BrevoEmailProvider implements EmailProvider {
    public static final String TYPE = "BREVO";
    public static final String API_KEY = "apiKey";
    public static final String WEBHOOK_TOKEN = "webhookToken";
    public static final String SANDBOX = "sandbox";

    /** Brevo echoes this header in every webhook event. */
    static final String CUSTOM_HEADER = "X-Mailin-custom";

    /** Prefix of the message reference inside {@link #CUSTOM_HEADER}. */
    static final String REFERENCE_KEY = "libreoutbox-message-id";

    static final String IDEMPOTENCY_HEADER = "idempotencyKey";

    private static final Logger log = LoggerFactory.getLogger(BrevoEmailProvider.class);

    private static final ProviderDescriptor DESCRIPTOR =
            new ProviderDescriptor(
                    TYPE,
                    "Brevo",
                    List.of(
                            SettingField.builder(API_KEY, "API key", SettingType.STRING)
                                    .required()
                                    .secret()
                                    .maxLength(512)
                                    .description("A Brevo API v3 key (SMTP & API > API keys).")
                                    .build(),
                            SettingField.builder(WEBHOOK_TOKEN, "Webhook token", SettingType.STRING)
                                    .secret()
                                    .maxLength(512)
                                    .description(
                                            "When set, webhook calls must send it as a"
                                                    + " bearer token (Brevo webhook auth) or as"
                                                    + " the basic auth password.")
                                    .build(),
                            SettingField.builder(SANDBOX, "Sandbox", SettingType.BOOLEAN)
                                    .defaultValue(false)
                                    .description("Validate requests without sending email.")
                                    .build()),
                    100,
                    true,
                    true,
                    false);

    private final BrevoApi api;
    private final int concurrency;
    private final BrevoFeedbackHandler feedback = new BrevoFeedbackHandler();

    public BrevoEmailProvider(BrevoApi api, int concurrency) {
        this.api = api;
        this.concurrency = concurrency;
    }

    @Override
    public ProviderDescriptor descriptor() {
        return DESCRIPTOR;
    }

    @Override
    public Optional<FeedbackHandler> feedback() {
        return Optional.of(feedback);
    }

    @Override
    public List<SendResult> send(EmailConnection connection, List<OutboundEmail> emails) {
        String apiKey = connection.secret(API_KEY);

        if (apiKey == null) {
            SendFailure invalid = BrevoFailures.failure(BrevoFailures.CONFIGURATION_INVALID, null);

            return emails.stream().map(email -> SendResult.failed(invalid)).toList();
        }

        SendResult[] results = new SendResult[emails.size()];
        Semaphore permits = new Semaphore(concurrency);
        String sandbox = connection.flag(SANDBOX) ? "drop" : null;

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int index = 0; index < emails.size(); index++) {
                int position = index;
                executor.execute(() ->
                        results[position] =
                                withPermit(
                                        permits,
                                        () -> sendOne(apiKey, sandbox, emails.get(position))));
            }
        }

        return Arrays.asList(results);
    }

    private static SendResult withPermit(Semaphore permits, Supplier<SendResult> send) {
        try {
            permits.acquire();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            return SendResult.failed(BrevoFailures.failure(BrevoFailures.UNAVAILABLE, null));
        }

        try {
            return send.get();
        } finally {
            permits.release();
        }
    }

    private SendResult sendOne(String apiKey, String sandbox, OutboundEmail email) {
        try {
            BrevoSendResponse response =
                    api.sendTransactionalEmail(apiKey, sandbox, request(email));
            String messageId = response == null ? null : response.firstMessageId();

            return SendResult.accepted(messageId != null ? messageId : fallbackId(email));
        } catch (RestClientResponseException exception) {
            SendFailure failure = BrevoFailures.ofResponse(exception);
            log.debug("Brevo rejected an email with {}", failure.code());

            return SendResult.failed(failure);
        } catch (ResourceAccessException exception) {
            return SendResult.failed(BrevoFailures.ofNetwork(exception));
        } catch (RuntimeException exception) {
            log.warn("Unexpected Brevo failure: {}", exception.getClass().getName());

            return SendResult.failed(BrevoFailures.failure(BrevoFailures.UNAVAILABLE, null));
        }
    }

    static BrevoSendRequest request(OutboundEmail email) {
        Map<String, String> headers = new LinkedHashMap<>();
        email.headers()
                .forEach((name, value) -> {
                    if (!OutboundEmail.MESSAGE_ID.equalsIgnoreCase(name)) {
                        headers.put(name, value);
                    }
                });
        headers.put(CUSTOM_HEADER, REFERENCE_KEY + ":" + email.reference());
        headers.put(IDEMPOTENCY_HEADER, email.reference());

        return new BrevoSendRequest(
                new BrevoAddress(email.fromEmail(), email.fromName()),
                List.of(new BrevoAddress(email.to(), null)),
                email.replyTo() == null ? null : new BrevoAddress(email.replyTo(), null),
                email.subject(),
                email.html(),
                email.text(),
                headers);
    }

    /** Brevo always returns an id on success; this only guards against an empty body. */
    private static String fallbackId(OutboundEmail email) {
        return "libreoutbox:" + email.reference();
    }
}
