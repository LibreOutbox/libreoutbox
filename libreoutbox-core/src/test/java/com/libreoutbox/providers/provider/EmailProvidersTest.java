// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.EmailProvider;
import com.libreoutbox.provider.api.FailureKind;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.ProviderDescriptor;
import com.libreoutbox.provider.api.SendResult;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class EmailProvidersTest {

    @Test
    void given_batchLargerThanProviderMaximum_when_send_then_splitIntoProviderBatches() {
        // GIVEN
        List<Integer> batchSizes = new ArrayList<>();
        EmailProviders providers =
                new EmailProviders(
                        List.of(
                                provider(
                                        "FAKE",
                                        2,
                                        emails -> {
                                            batchSizes.add(emails.size());

                                            return emails.stream()
                                                    .map(email ->
                                                            SendResult.accepted(email.reference()))
                                                    .toList();
                                        })));

        // WHEN
        List<SendResult> results = providers.send(provider("FAKE"), emails(5));

        // THEN
        assertThat(batchSizes).containsExactly(2, 2, 1);
        assertThat(results)
                .extracting(result -> ((SendResult.Accepted) result).providerMessageId())
                .containsExactly("r0", "r1", "r2", "r3", "r4");
        assertThat(providers.has("FAKE")).isTrue();
        assertThat(providers.all()).hasSize(1);
    }

    @Test
    void given_faultyProvider_when_send_then_batchFailsTemporarily() {
        // GIVEN
        EmailProviders throwing =
                new EmailProviders(
                        List.of(
                                provider(
                                        "BOOM",
                                        10,
                                        emails -> {
                                            throw new IllegalStateException(
                                                    "contains ada@example.com");
                                        })));
        EmailProviders short1 =
                new EmailProviders(List.of(provider("SHORT", 10, emails -> List.of())));

        // WHEN
        SendResult thrown = throwing.sendOne(provider("BOOM"), emails(1).getFirst());
        SendResult missing = short1.sendOne(provider("SHORT"), emails(1).getFirst());

        // THEN
        assertThat(((SendResult.Failed) thrown).failure().kind()).isEqualTo(FailureKind.TEMPORARY);
        assertThat(((SendResult.Failed) missing).failure().code())
                .isEqualTo(EmailProviders.PROVIDER_ERROR);
    }

    @Test
    void given_providerLeavingAResultSlotEmpty_when_send_then_onlyThatEmailFailsTemporarily() {
        // GIVEN
        EmailProviders providers =
                new EmailProviders(
                        List.of(
                                provider(
                                        "GAPS",
                                        10,
                                        emails ->
                                                Arrays.asList(
                                                        SendResult.accepted("m0"),
                                                        null,
                                                        SendResult.accepted("m2")))));

        // WHEN
        List<SendResult> results = providers.send(provider("GAPS"), emails(3));

        // THEN
        assertThat(results).hasSize(3).doesNotContainNull();
        assertThat(results.get(0)).isEqualTo(SendResult.accepted("m0"));
        assertThat(((SendResult.Failed) results.get(1)).failure().code())
                .isEqualTo(EmailProviders.PROVIDER_ERROR);
        assertThat(((SendResult.Failed) results.get(1)).failure().kind())
                .isEqualTo(FailureKind.TEMPORARY);
        assertThat(results.get(2)).isEqualTo(SendResult.accepted("m2"));
    }

    @Test
    void given_providerReturningNoList_when_send_then_batchFailsTemporarily() {
        // GIVEN
        EmailProviders providers =
                new EmailProviders(List.of(provider("NULL", 10, emails -> null)));

        // WHEN
        SendResult result = providers.sendOne(provider("NULL"), emails(1).getFirst());

        // THEN
        assertThat(((SendResult.Failed) result).failure().code())
                .isEqualTo(EmailProviders.PROVIDER_ERROR);
    }

    @Test
    void given_unknownTypeOrDuplicateProviders_when_used_then_permanentFailureOrStartupError() {
        // GIVEN
        EmailProviders providers = new EmailProviders(List.of());

        // WHEN
        SendResult result = providers.sendOne(provider("NONE"), emails(1).getFirst());
        Throwable duplicate =
                catchThrowable(() ->
                        new EmailProviders(
                                List.of(
                                        provider("A", 1, e -> List.of()),
                                        provider("A", 1, e -> List.of()))));

        // THEN
        assertThat(((SendResult.Failed) result).failure().code())
                .isEqualTo("PROVIDER_TYPE_UNAVAILABLE");
        assertThat(duplicate).isInstanceOf(IllegalStateException.class);
    }

    private static EmailProvider provider(
            String type, int maxBatch, Function<List<OutboundEmail>, List<SendResult>> send) {
        return new EmailProvider() {
            @Override
            public ProviderDescriptor descriptor() {
                return new ProviderDescriptor(type, type, List.of(), maxBatch, false, false, false);
            }

            @Override
            public List<SendResult> send(EmailConnection provider, List<OutboundEmail> emails) {
                return send.apply(emails);
            }
        };
    }

    private static EmailConnection provider(String type) {
        return new EmailConnection(
                UUID.randomUUID(),
                UUID.randomUUID(),
                type,
                "a@example.com",
                null,
                null,
                Map.of(),
                Map.of());
    }

    private static List<OutboundEmail> emails(int count) {
        List<OutboundEmail> emails = new ArrayList<>();

        for (int index = 0; index < count; index++) {
            emails.add(
                    new OutboundEmail(
                            "r" + index,
                            "a@example.com",
                            null,
                            null,
                            "b@example.com",
                            "S",
                            "<p/>",
                            null,
                            Map.of()));
        }

        return emails;
    }
}
