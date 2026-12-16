// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.awsses;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.EmailProvider;
import com.libreoutbox.provider.api.FeedbackHandler;
import com.libreoutbox.provider.api.OutboundDestinations;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.ProviderDescriptor;
import com.libreoutbox.provider.api.SendFailure;
import com.libreoutbox.provider.api.SendResult;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.SesV2Exception;

/**
 * One SES request per rendered recipient preserves individual tracking, headers and correlation.
 * Only the durable delivery worker retries submissions. SES does not accept an idempotency key.
 *
 * <p>All batches on a node share {@code concurrency} request slots. Each batch drains its emails
 * with at most that many workers, so a fair semaphore interleaves concurrent batches (and thus
 * workspaces) instead of queueing one large batch ahead of the others. Throughput per node is
 * roughly {@code concurrency} divided by the SES request latency.
 */
public final class AwsSesEmailProvider implements EmailProvider, AutoCloseable {
    private final AwsClients clients;
    private final FeedbackHandler feedback;
    private final Semaphore slots;
    private final int concurrency;

    public AwsSesEmailProvider(
            AwsSesProviderProperties properties, OutboundDestinations destinations) {
        this(
                new AwsClients(properties),
                new SnsCertificates(destinations, properties),
                properties.concurrency());
    }

    AwsSesEmailProvider(AwsClients clients, SnsCertificates certificates, int concurrency) {
        this.clients = clients;
        this.feedback = new AwsSesFeedbackHandler(certificates, clients);
        this.slots = new Semaphore(concurrency, true);
        this.concurrency = concurrency;
    }

    @Override
    public ProviderDescriptor descriptor() {
        return AwsSesSettings.DESCRIPTOR;
    }

    @Override
    public Optional<FeedbackHandler> feedback() {
        return Optional.of(feedback);
    }

    @Override
    public List<SendResult> send(EmailConnection connection, List<OutboundEmail> emails) {
        SesV2Client ses = clients.ses(connection.text(AwsSesSettings.REGION));
        SendResult[] results = new SendResult[emails.size()];
        AtomicInteger next = new AtomicInteger();
        int workers = Math.min(concurrency, emails.size());

        // Closing the executor waits for every worker, which publishes their results.
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int worker = 0; worker < workers; worker++) {
                executor.execute(() -> drain(ses, connection, emails, results, next));
            }
        }

        return List.of(completed(results));
    }

    /** Emails that were not submitted (interrupted or failed worker) are retried later. */
    private static SendResult[] completed(SendResult[] results) {
        for (int index = 0; index < results.length; index++) {
            if (results[index] == null) {
                results[index] =
                        SendResult.failed(
                                SendFailure.temporary(
                                        "SES_NOT_ATTEMPTED",
                                        "The email was not submitted to Amazon SES."));
            }
        }

        return results;
    }

    private void drain(
            SesV2Client ses,
            EmailConnection connection,
            List<OutboundEmail> emails,
            SendResult[] results,
            AtomicInteger next) {
        for (int index = next.getAndIncrement();
                index < emails.size() && !Thread.currentThread().isInterrupted();
                index = next.getAndIncrement()) {
            try {
                slots.acquire();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }

            try {
                results[index] = submit(ses, connection, emails.get(index));
            } finally {
                slots.release();
            }
        }
    }

    private static SendResult submit(
            SesV2Client ses, EmailConnection connection, OutboundEmail email) {
        try {
            return SendResult.accepted(
                    ses.sendEmail(AwsSesMessages.request(connection, email)).messageId());
        } catch (SesV2Exception failure) {
            return SendResult.failed(classify(failure, email));
        } catch (SdkException failure) {
            return SendResult.failed(
                    SendFailure.temporary("SES_UNAVAILABLE", "Could not reach Amazon SES."));
        } catch (IllegalArgumentException failure) {
            return SendResult.failed(
                    SendFailure.permanent(
                            "SES_INVALID_MESSAGE", "Check the sender and email settings."));
        } catch (RuntimeException failure) {
            // Preserve successful submissions elsewhere in this batch.
            return SendResult.failed(
                    SendFailure.temporary(
                            "SES_SUBMISSION_FAILED", "Amazon SES submission failed."));
        }
    }

    private static SendFailure classify(SesV2Exception failure, OutboundEmail email) {
        var details = failure.awsErrorDetails();
        String code = details == null ? null : details.errorCode();
        if ("LimitExceededException".equals(code)) {
            return SendFailure.temporary(
                    "SES_QUOTA_EXCEEDED", "Amazon SES reached a resource limit.");
        }
        if ("SendingPausedException".equals(code)) {
            return SendFailure.temporary("SES_SENDING_PAUSED", "Amazon SES sending is paused.");
        }
        if ("AccountSuspendedException".equals(code)) {
            return SendFailure.temporary(
                    "SES_ACCOUNT_SUSPENDED", "The Amazon SES account is suspended.");
        }

        // Sending-rate throttling; quota and account conditions are handled above.
        if ("TooManyRequestsException".equals(code)
                || "ThrottlingException".equals(code)
                || "Throttling".equals(code)
                || failure.statusCode() == 429
                || failure.isThrottlingException()) {
            return SendFailure.temporary("SES_RATE_LIMITED", "Amazon SES throttled the request.");
        }

        if (failure.statusCode() >= 500 || failure.statusCode() == 408) {
            return SendFailure.temporary(
                    "SES_UNAVAILABLE", "Amazon SES is temporarily unavailable.");
        }

        return switch (failure.statusCode()) {
            case 401, 403 ->
                    SendFailure.permanent(
                            "SES_FORBIDDEN",
                            AwsSesAccessDenied.explain(
                                    details == null ? null : details.errorMessage(),
                                    email.fromEmail()));
            case 404 ->
                    SendFailure.permanent(
                            "SES_NOT_FOUND", "Check the configuration set and region.");
            default ->
                    SendFailure.permanent(
                            "SES_REJECTED",
                            "Check the verified identity, recipient, account status and content.");
        };
    }

    @Override
    public void close() {
        clients.close();
    }
}
