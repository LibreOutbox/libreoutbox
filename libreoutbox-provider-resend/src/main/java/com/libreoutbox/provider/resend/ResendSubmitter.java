// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend;

import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.SendFailure;
import com.libreoutbox.provider.resend.client.ResendApi;
import com.libreoutbox.provider.resend.client.ResendBatchResponse;
import com.libreoutbox.provider.resend.client.ResendSendRequest;
import com.libreoutbox.provider.resend.client.ResendSendResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Makes one request to Resend and normalizes its outcome. A request without a clear answer
 * (timeout, connection error, 5xx) is repeated once with the same body and idempotency key, so
 * Resend returns the first answer instead of sending again. This matters because a later retry of
 * the message is rendered again and is not the same request any more.
 */
final class ResendSubmitter {
    private static final Logger log = LoggerFactory.getLogger(ResendSubmitter.class);
    private static final Duration REPEAT_DELAY = Duration.ofMillis(500);

    /** The outcome of a request. */
    sealed interface Outcome<T> {
        /** Resend answered with success; the body is {@code null} when it was empty. */
        record Accepted<T>(T body) implements Outcome<T> {}

        /** Resend accepted these emails in an earlier request, whose ids are not known. */
        record AcceptedBefore<T>() implements Outcome<T> {}

        /**
         * Resend did not accept the request.
         *
         * @param invalid whether Resend found the request itself invalid
         */
        record Refused<T>(SendFailure failure, boolean invalid) implements Outcome<T> {}
    }

    private final ResendApi api;
    private final Clock clock;

    ResendSubmitter(ResendApi api, Clock clock) {
        this.api = api;
        this.clock = clock;
    }

    Outcome<ResendSendResponse> submit(String apiKey, OutboundEmail email) {
        ResendSendRequest request = ResendMessages.request(email);

        return repeatable(() -> api.sendEmail(authorization(apiKey), email.reference(), request));
    }

    Outcome<ResendBatchResponse> submit(String apiKey, List<OutboundEmail> emails) {
        List<ResendSendRequest> requests = emails.stream().map(ResendMessages::request).toList();
        String key = ResendMessages.batchKey(emails);

        return repeatable(
                () -> api.sendBatch(authorization(apiKey), key, ResendApi.PERMISSIVE, requests));
    }

    private <T> Outcome<T> repeatable(Supplier<T> request) {
        Outcome<T> first = attempt(request);

        return unclear(first) && pause() ? attempt(request) : first;
    }

    private static boolean unclear(Outcome<?> outcome) {
        return outcome instanceof Outcome.Refused<?> refused
                && (ResendFailures.TIMEOUT.equals(refused.failure().code())
                        || ResendFailures.UNAVAILABLE.equals(refused.failure().code()));
    }

    private <T> Outcome<T> attempt(Supplier<T> request) {
        try {
            return new Outcome.Accepted<>(request.get());
        } catch (RestClientResponseException exception) {
            if (ResendFailures.alreadyAccepted(exception)) {
                log.info("Resend had already accepted a retried request");

                return new Outcome.AcceptedBefore<>();
            }

            SendFailure failure = ResendFailures.ofResponse(exception, clock);
            log.debug("Resend refused a request with {}", failure.code());

            return new Outcome.Refused<>(
                    failure, ResendFailures.REQUEST_REJECTED.equals(failure.code()));
        } catch (ResourceAccessException exception) {
            return new Outcome.Refused<>(ResendFailures.ofNetwork(exception), false);
        } catch (RuntimeException exception) {
            log.warn("Unexpected Resend failure: {}", exception.getClass().getName());

            return new Outcome.Refused<>(
                    ResendFailures.failure(ResendFailures.UNAVAILABLE, null), false);
        }
    }

    private static boolean pause() {
        try {
            Thread.sleep(REPEAT_DELAY);

            return true;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            return false;
        }
    }

    private static String authorization(String apiKey) {
        return "Bearer " + apiKey;
    }
}
