// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * An email provider: submits outbound emails through one kind of connection (SMTP, an HTTP API) and
 * optionally turns the provider's webhooks into normalized feedback events.
 *
 * <p>Implementations are stateless with respect to tenants: every call receives the connection it
 * sends through, so one provider bean serves every workspace. They must be thread-safe, must never
 * log email content, addresses beyond their domain, or secrets, and must answer within their own
 * timeouts because the delivery worker calls them outside any database transaction.
 */
public interface EmailProvider {
    /** What the provider is called and which settings its connections have. */
    ProviderDescriptor descriptor();

    /** The connection type this provider handles, for example {@code SMTP}. */
    default String type() {
        return descriptor().type();
    }

    /**
     * Submits a batch of emails (at most {@link ProviderDescriptor#maxBatchSize()}) through the
     * connection and returns one result per email, in the same order. Failures of single emails are
     * results, not exceptions; a failure of the whole batch (unreachable server, rejected
     * credentials) is reported as the same failed result for every email. Submission is not
     * delivery to the inbox: delivery is reported later through {@link #feedback()}, when the
     * provider supports it.
     */
    List<SendResult> send(EmailConnection connection, List<OutboundEmail> emails);

    /**
     * The send rate of connections without their own limit, when the service allows less than the
     * server's default rate; empty to use the server's default. It may depend on the connection's
     * non-secret settings. It is read for every queued message, so it must be cheap.
     */
    default OptionalInt defaultSendsPerSecond(Map<String, Object> settings) {
        return OptionalInt.empty();
    }

    /** Turns the provider's webhook calls into normalized events, when the provider has them. */
    default Optional<FeedbackHandler> feedback() {
        return Optional.empty();
    }
}
