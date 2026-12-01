// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.testkit;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.EmailProvider;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.ProviderDescriptor;
import com.libreoutbox.provider.api.SendResult;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A provider without feedback that cannot fail and sends one email per batch: the optional parts of
 * the contract are skipped.
 */
class MinimalProviderContractTest extends EmailProviderContractTest {
    private final AtomicInteger received = new AtomicInteger();

    private final EmailProvider provider =
            new EmailProvider() {
                @Override
                public ProviderDescriptor descriptor() {
                    return new ProviderDescriptor(
                            "MINIMAL", "Minimal", List.of(), 1, false, false, true);
                }

                @Override
                public List<SendResult> send(
                        EmailConnection connection, List<OutboundEmail> emails) {
                    received.addAndGet(emails.size());

                    return emails.stream()
                            .map(email -> SendResult.accepted(email.reference()))
                            .toList();
                }
            };

    @Override
    protected EmailProvider provider() {
        return provider;
    }

    @Override
    protected EmailConnection connection() {
        return new EmailConnection(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "MINIMAL",
                "hello@example.org",
                null,
                null,
                Map.of(),
                Map.of());
    }

    @Override
    protected Optional<EmailConnection> givenTemporaryFailure() {
        return Optional.empty();
    }

    @Override
    protected int receivedCount() {
        return received.get();
    }
}
