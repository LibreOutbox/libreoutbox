// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend;

import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.SendFailure;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.provider.resend.ResendSubmitter.Outcome;
import com.libreoutbox.provider.resend.client.ResendBatchResponse;
import com.libreoutbox.provider.resend.client.ResendSendResponse;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/** Submits emails one by one or as one batch, and returns one result per email in order. */
final class ResendSender {
    private final ResendSubmitter submitter;
    private final int concurrency;

    ResendSender(ResendSubmitter submitter, int concurrency) {
        this.submitter = submitter;
        this.concurrency = concurrency;
    }

    /**
     * One request per email, a bounded number of them in flight. After a failure that affects the
     * whole connection, such as the rate limit, the remaining emails get it without a request.
     */
    List<SendResult> sendEach(String apiKey, List<OutboundEmail> emails) {
        SendResult[] results = new SendResult[emails.size()];
        AtomicInteger next = new AtomicInteger();
        AtomicReference<SendFailure> stopped = new AtomicReference<>();
        Runnable worker =
                () -> {
                    for (int index = next.getAndIncrement();
                            index < results.length;
                            index = next.getAndIncrement()) {
                        results[index] = sendUnlessStopped(apiKey, emails.get(index), stopped);
                    }
                };

        // Closing the executor waits for every worker, which publishes their results.
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int count = 0; count < Math.min(concurrency, results.length); count++) {
                executor.execute(worker);
            }
        }

        return Arrays.asList(results);
    }

    /**
     * One request for all emails. When Resend refuses the whole batch as invalid, its emails are
     * sent one by one, so an invalid one does not stop the others.
     */
    List<SendResult> sendBatch(String apiKey, List<OutboundEmail> emails) {
        return switch (submitter.submit(apiKey, emails)) {
            case Outcome.Accepted<ResendBatchResponse>(ResendBatchResponse body) ->
                    results(emails, body);
            case Outcome.AcceptedBefore<ResendBatchResponse>() ->
                    emails.stream().map(email -> accepted(email, null)).toList();
            case Outcome.Refused<ResendBatchResponse>(SendFailure failure, boolean invalid) ->
                    invalid
                            ? sendEach(apiKey, emails)
                            : emails.stream().map(email -> SendResult.failed(failure)).toList();
        };
    }

    private SendResult sendUnlessStopped(
            String apiKey, OutboundEmail email, AtomicReference<SendFailure> stopped) {
        SendFailure reason = stopped.get();

        if (reason != null) {
            return SendResult.failed(reason);
        }

        return switch (submitter.submit(apiKey, email)) {
            case Outcome.Accepted<ResendSendResponse>(ResendSendResponse body) ->
                    accepted(email, body);
            case Outcome.AcceptedBefore<ResendSendResponse>() -> accepted(email, null);
            case Outcome.Refused<ResendSendResponse>(SendFailure failure, boolean invalid) -> {
                if (ResendFailures.affectsConnection(failure)) {
                    stopped.compareAndSet(null, failure);
                }

                yield SendResult.failed(failure);
            }
        };
    }

    /** Matches the ids of a batch to its emails: invalid emails are listed apart, by index. */
    private static List<SendResult> results(
            List<OutboundEmail> emails, ResendBatchResponse response) {
        List<ResendSendResponse> ids = response == null ? List.of() : response.data();
        Set<Integer> invalid =
                response == null
                        ? Set.of()
                        : response.errors().stream()
                                .map(ResendBatchResponse.InvalidEmail::index)
                                .collect(Collectors.toSet());
        boolean onlyAccepted = ids.size() == emails.size() - invalid.size();
        boolean everyEmail = ids.size() == emails.size();
        SendFailure rejected = ResendFailures.failure(ResendFailures.REQUEST_REJECTED, null);
        List<SendResult> results = new ArrayList<>(emails.size());
        int position = 0;

        for (int index = 0; index < emails.size(); index++) {
            if (invalid.contains(index)) {
                results.add(SendResult.failed(rejected));
                continue;
            }

            ResendSendResponse id = null;

            if (onlyAccepted) {
                id = ids.get(position++);
            } else if (everyEmail) {
                id = ids.get(index);
            }

            results.add(accepted(emails.get(index), id));
        }

        return results;
    }

    /** Without an id from Resend, feedback still finds the message by its reference tag. */
    private static SendResult accepted(OutboundEmail email, ResendSendResponse response) {
        boolean known = response != null && response.id() != null && !response.id().isBlank();

        return SendResult.accepted(known ? response.id() : "libreoutbox:" + email.reference());
    }
}
