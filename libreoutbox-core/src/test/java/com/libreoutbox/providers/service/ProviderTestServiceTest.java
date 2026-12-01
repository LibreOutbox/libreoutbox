// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.contacts.service.SuppressionService;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.providers.api.dto.ProviderTestResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ProviderTestServiceTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID PROVIDER = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final String TO = "ada@example.com";

    private final ProviderService providers = mock(ProviderService.class);
    private final ProviderResolver resolver = mock(ProviderResolver.class);
    private final SuppressionService suppressions = mock(SuppressionService.class);
    private final ProviderTestService tests =
            new ProviderTestService(
                    providers, resolver, suppressions, Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void provider() {
        when(providers.resolveForTest(WORKSPACE, PROVIDER))
                .thenReturn(
                        new EmailConnection(
                                PROVIDER,
                                WORKSPACE,
                                "FAKE",
                                "hello@example.org",
                                "Example",
                                null,
                                Map.of(),
                                Map.of()));
        when(resolver.sendNow(any(), any())).thenReturn(SendResult.accepted("id-1"));
    }

    @Test
    void given_unsuppressedAddress_when_test_then_sentAndRecorded() {
        // WHEN
        ProviderTestResponse response = tests.test(WORKSPACE, PROVIDER, TO);

        // THEN
        assertThat(response.success()).isTrue();
        verify(providers).recordTest(WORKSPACE, PROVIDER, NOW, true);
    }

    @Test
    void given_suppressedAddress_when_test_then_refusedWithoutSending() {
        // GIVEN
        when(suppressions.isSuppressed(WORKSPACE, TO)).thenReturn(true);

        // WHEN
        ProviderTestResponse response = tests.test(WORKSPACE, PROVIDER, TO);

        // THEN
        assertThat(response.success()).isFalse();
        assertThat(response.errorCode()).isEqualTo(ProviderTestService.SUPPRESSED_ADDRESS);
        verify(resolver, never()).sendNow(any(), any());
        verify(providers, never()).recordTest(any(), any(), any(), anyBoolean());
    }

    @Test
    void given_workspaceAtItsHourlyLimit_when_test_then_rateLimitedWithoutSending() {
        // GIVEN
        for (int sent = 0; sent < ProviderTestService.TESTS_PER_HOUR; sent++) {
            tests.test(WORKSPACE, PROVIDER, TO);
        }

        // WHEN
        ApiException exception =
                catchThrowableOfType(ApiException.class, () -> tests.test(WORKSPACE, PROVIDER, TO));

        // THEN
        assertThat(exception.code()).isEqualTo(ErrorCode.RATE_LIMITED);
        verify(resolver, times(ProviderTestService.TESTS_PER_HOUR)).sendNow(any(), any());
        verify(providers, times(ProviderTestService.TESTS_PER_HOUR))
                .recordTest(eq(WORKSPACE), eq(PROVIDER), any(), anyBoolean());
    }
}
