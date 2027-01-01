// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.EmailProvider;
import com.libreoutbox.provider.api.FeedbackHandler;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.ProviderDescriptor;
import com.libreoutbox.provider.api.SendFailure;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.provider.resend.client.ResendApi;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Sends through the Resend API and parses Resend's signed webhooks.
 *
 * <ul>
 *   <li>A connection chooses its sending mode. {@code SINGLE} (the default) submits every email in
 *       its own request with its reference as idempotency key. {@code BATCH} submits up to 100
 *       emails per request, which counts once against Resend's rate limit (10 requests per second
 *       and team by default): about 1,000 instead of 10 emails per second.
 *   <li>Every email carries its reference as a tag, which Resend repeats in every webhook event.
 *   <li>Resend tracks opens and clicks per sending domain, without a switch per email. With
 *       LibreOutbox as the tracking source, tracking should be off for the domain in Resend.
 * </ul>
 */
public class ResendEmailProvider implements EmailProvider {
    public static final String TYPE = ResendSettings.TYPE;

    /** Resend's default limit of requests per second and team. */
    static final int REQUESTS_PER_SECOND = 10;

    private final ResendSender sender;
    private final ResendFeedbackHandler feedback;

    public ResendEmailProvider(ResendApi api, int concurrency, Clock clock) {
        this.sender = new ResendSender(new ResendSubmitter(api, clock), concurrency);
        this.feedback = new ResendFeedbackHandler(clock);
    }

    @Override
    public ProviderDescriptor descriptor() {
        return ResendSettings.DESCRIPTOR;
    }

    @Override
    public Optional<FeedbackHandler> feedback() {
        return Optional.of(feedback);
    }

    /** One request per email must stay within Resend's request limit; batches need no own rate. */
    @Override
    public OptionalInt defaultSendsPerSecond(Map<String, Object> settings) {
        return ResendSettings.BATCH.equals(settings.get(ResendSettings.SENDING_MODE))
                ? OptionalInt.empty()
                : OptionalInt.of(REQUESTS_PER_SECOND);
    }

    @Override
    public List<SendResult> send(EmailConnection connection, List<OutboundEmail> emails) {
        String apiKey = connection.secret(ResendSettings.API_KEY);

        if (apiKey == null) {
            SendFailure invalid =
                    ResendFailures.failure(ResendFailures.CONFIGURATION_INVALID, null);

            return emails.stream().map(email -> SendResult.failed(invalid)).toList();
        }

        boolean batch =
                ResendSettings.BATCH.equals(connection.text(ResendSettings.SENDING_MODE))
                        && emails.size() > 1;

        return batch ? sender.sendBatch(apiKey, emails) : sender.sendEach(apiKey, emails);
    }
}
