// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.provider;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.EmailProvider;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.SendFailure;
import com.libreoutbox.provider.api.SendResult;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The email providers on the classpath (each provider module registers one bean), by type. Sends
 * are split into the provider's maximum batch size, and a provider that throws instead of returning
 * results fails its batch temporarily, so one faulty provider never breaks delivery.
 */
@Component
public class EmailProviders {
    /** Error code of an unexpected exception thrown by a provider. */
    public static final String PROVIDER_ERROR = "PROVIDER_ERROR";

    private static final Logger log = LoggerFactory.getLogger(EmailProviders.class);

    private final Map<String, EmailProvider> providers = new TreeMap<>();

    public EmailProviders(List<EmailProvider> available) {
        for (EmailProvider provider : available) {
            if (providers.putIfAbsent(provider.type(), provider) != null) {
                throw new IllegalStateException("Two email providers for type " + provider.type());
            }
        }
    }

    public Optional<EmailProvider> find(String type) {
        return Optional.ofNullable(providers.get(type));
    }

    public boolean has(String type) {
        return providers.containsKey(type);
    }

    /** Every registered provider, ordered by type. */
    public Collection<EmailProvider> all() {
        return providers.values();
    }

    /** Sends through the implementation of the provider's type; one result per email, in order. */
    public List<SendResult> send(EmailConnection connection, List<OutboundEmail> emails) {
        EmailProvider provider = find(connection.type()).orElse(null);

        if (provider == null) {
            SendFailure missing =
                    SendFailure.permanent(
                            "PROVIDER_TYPE_UNAVAILABLE", "The provider type is not installed.");

            return emails.stream().map(email -> SendResult.failed(missing)).toList();
        }

        List<SendResult> results = new ArrayList<>(emails.size());
        int batchSize = provider.descriptor().maxBatchSize();

        for (int from = 0; from < emails.size(); from += batchSize) {
            List<OutboundEmail> batch =
                    emails.subList(from, Math.min(emails.size(), from + batchSize));
            results.addAll(sendBatch(provider, connection, batch));
        }

        return Collections.unmodifiableList(results);
    }

    /** Sends one email synchronously (test sends). */
    public SendResult sendOne(EmailConnection connection, OutboundEmail email) {
        return send(connection, List.of(email)).get(0);
    }

    private static List<SendResult> sendBatch(
            EmailProvider provider, EmailConnection connection, List<OutboundEmail> batch) {
        try {
            List<SendResult> results = provider.send(connection, batch);

            if (results != null && results.size() == batch.size()) {
                return withoutMissing(provider, results);
            }

            log.warn(
                    "Provider {} returned {} results for {} emails",
                    provider.type(),
                    results == null ? 0 : results.size(),
                    batch.size());
        } catch (RuntimeException exception) {
            // Only the type: messages of provider exceptions may contain addresses.
            log.warn("Provider {} failed: {}", provider.type(), exception.getClass().getName());
        }

        return batch.stream().map(email -> SendResult.failed(providerError())).toList();
    }

    /** Keeps every result the provider returned and fails only the emails it returned none for. */
    private static List<SendResult> withoutMissing(
            EmailProvider provider, List<SendResult> results) {
        long missing = results.stream().filter(Objects::isNull).count();

        if (missing == 0) {
            return results;
        }

        log.warn("Provider {} returned no result for {} emails", provider.type(), missing);

        return results.stream()
                .map(result -> result != null ? result : SendResult.failed(providerError()))
                .toList();
    }

    private static SendFailure providerError() {
        return SendFailure.temporary(PROVIDER_ERROR, "The email could not be sent.");
    }
}
