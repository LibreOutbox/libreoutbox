// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.messaging.repository.FeedbackInboxRepository;
import com.libreoutbox.messaging.repository.ProviderFeedbackEventRepository;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.FeedbackRejectedException;
import com.libreoutbox.provider.api.FeedbackRequest;
import com.libreoutbox.providers.model.FeedbackTarget;
import com.libreoutbox.providers.service.ProviderResolver;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

class FeedbackIngestionTest {
    @Test
    void given_verificationUnavailable_when_ingest_then_serviceUnavailableWithoutPersistence() {
        // GIVEN
        var providers = mock(ProviderResolver.class);
        var limiter = mock(FeedbackRateLimiter.class);
        var events = mock(ProviderFeedbackEventRepository.class);
        var inbox = mock(FeedbackInboxRepository.class);
        var ingestion =
                new FeedbackIngestion(
                        providers,
                        limiter,
                        events,
                        inbox,
                        Clock.systemUTC(),
                        mock(PlatformTransactionManager.class));
        var provider =
                new EmailConnection(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "AWS_SES",
                        "sender@example.org",
                        null,
                        null,
                        Map.of(),
                        Map.of());
        var target =
                new FeedbackTarget(
                        provider,
                        (connection, request) -> {
                            throw new FeedbackRejectedException(
                                    FeedbackRejectedException.Reason.UNAVAILABLE);
                        });
        when(providers.feedbackTarget("token")).thenReturn(Optional.of(target));
        when(limiter.tryAcquire(provider.id())).thenReturn(true);

        // WHEN
        var failure =
                catchThrowableOfType(
                        ApiException.class,
                        () ->
                                ingestion.ingest(
                                        "token", new FeedbackRequest(Map.of(), new byte[0])));

        // THEN
        assertThat(failure.code()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
        assertThat(failure.code().status().value()).isEqualTo(503);
        verifyNoInteractions(events, inbox);
    }
}
