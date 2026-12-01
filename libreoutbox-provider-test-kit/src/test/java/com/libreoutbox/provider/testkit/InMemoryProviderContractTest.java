// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.testkit;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.EmailProvider;
import com.libreoutbox.provider.api.FeedbackAuthenticity;
import com.libreoutbox.provider.api.FeedbackEvent;
import com.libreoutbox.provider.api.FeedbackHandler;
import com.libreoutbox.provider.api.FeedbackRejectedException;
import com.libreoutbox.provider.api.FeedbackRequest;
import com.libreoutbox.provider.api.FeedbackType;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.ProviderDescriptor;
import com.libreoutbox.provider.api.SendFailure;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.provider.api.SettingField;
import com.libreoutbox.provider.api.SettingType;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/** Runs the contract suite against a tiny in-memory provider, which also documents its use. */
class InMemoryProviderContractTest extends EmailProviderContractTest {
    private static final String REJECTED = "rejected@" + RECIPIENT_DOMAIN;
    private static final Pattern COMMA = Pattern.compile(",");

    private final InMemoryProvider provider = new InMemoryProvider();

    @Override
    protected EmailProvider provider() {
        return provider;
    }

    @Override
    protected EmailConnection connection() {
        return connection(false);
    }

    @Override
    protected Optional<EmailConnection> givenTemporaryFailure() {
        return Optional.of(connection(true));
    }

    @Override
    protected int receivedCount() {
        return provider.received.get();
    }

    @Override
    protected Optional<String> givenRejectedRecipient() {
        return Optional.of(REJECTED);
    }

    @Override
    protected Optional<FeedbackSamples> feedbackSamples() {
        return Optional.of(
                new FeedbackSamples(
                        connection(),
                        request("Bearer token-123", "DELIVERED,OPENED"),
                        List.of(FeedbackType.DELIVERED, FeedbackType.OPENED),
                        request("Bearer wrong", "DELIVERED"),
                        request("Bearer token-123", "")));
    }

    private static EmailConnection connection(boolean down) {
        return new EmailConnection(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "MEMORY",
                "hello@example.org",
                null,
                null,
                Map.of("down", down),
                Map.of("webhookToken", "token-123"));
    }

    private static FeedbackRequest request(String authorization, String body) {
        return new FeedbackRequest(
                Map.of("Authorization", List.of(authorization)),
                body.getBytes(StandardCharsets.UTF_8));
    }

    private static final class InMemoryProvider implements EmailProvider, FeedbackHandler {
        private final AtomicInteger received = new AtomicInteger();

        @Override
        public ProviderDescriptor descriptor() {
            return new ProviderDescriptor(
                    "MEMORY",
                    "In memory",
                    List.of(
                            SettingField.builder("down", "Down", SettingType.BOOLEAN).build(),
                            SettingField.builder("webhookToken", "Token", SettingType.STRING)
                                    .secret()
                                    .build()),
                    10,
                    true,
                    false,
                    true);
        }

        @Override
        public List<SendResult> send(EmailConnection connection, List<OutboundEmail> emails) {
            List<SendResult> results = new ArrayList<>();

            for (OutboundEmail email : emails) {
                if (connection.flag("down")) {
                    results.add(SendResult.failed(SendFailure.temporary("DOWN", "Down.")));
                } else if (email.to().equals(REJECTED)) {
                    results.add(
                            SendResult.failed(SendFailure.recipientRejected("REJECTED", "No.")));
                } else {
                    received.incrementAndGet();
                    results.add(SendResult.accepted(email.reference()));
                }
            }

            return results;
        }

        @Override
        public Optional<FeedbackHandler> feedback() {
            return Optional.of(this);
        }

        @Override
        public List<FeedbackEvent> parse(EmailConnection connection, FeedbackRequest request)
                throws FeedbackRejectedException {
            if (!FeedbackAuthenticity.hasToken(request, connection.secret("webhookToken"))) {
                throw new FeedbackRejectedException(
                        FeedbackRejectedException.Reason.UNAUTHENTICATED);
            }

            String body = new String(request.body(), StandardCharsets.UTF_8);

            if (body.isBlank()) {
                throw new FeedbackRejectedException(FeedbackRejectedException.Reason.MALFORMED);
            }

            List<FeedbackEvent> events = new ArrayList<>();

            for (String type : COMMA.split(body, -1)) {
                events.add(
                        new FeedbackEvent(
                                FeedbackAuthenticity.eventId("memory", type),
                                FeedbackType.valueOf(type),
                                null,
                                "provider-1",
                                null,
                                null,
                                null,
                                false,
                                type));
            }

            return events;
        }
    }
}
