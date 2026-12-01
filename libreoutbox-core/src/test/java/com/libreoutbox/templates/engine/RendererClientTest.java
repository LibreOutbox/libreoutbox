// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.templates.config.RendererProperties;
import com.libreoutbox.templates.engine.RendererException.Kind;
import com.libreoutbox.templates.model.RendererRenderRequest;
import com.libreoutbox.templates.model.RendererRenderResponse;
import com.libreoutbox.templates.model.RendererTemplate;
import com.libreoutbox.templates.model.RendererValidateRequest;
import com.libreoutbox.templates.model.RendererValidation;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.util.UriBuilderFactory;

class RendererClientTest {
    private static final RendererValidateRequest VALIDATE =
            new RendererValidateRequest(
                    new RendererTemplate("s", null, "<p>h</p>", null), Map.of());
    private static final RendererValidation VALID =
            new RendererValidation(true, List.of(), List.of(), List.of());

    private final MutableClock clock = new MutableClock();
    private final RendererApi validateApi = mock(RendererApi.class);
    private final RendererApi renderApi = mock(RendererApi.class);
    private final List<Duration> sleeps = new ArrayList<>();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    @Test
    void given_healthyReplica_when_validate_then_itAnswersAndTheCallIsMeasured() {
        // GIVEN
        RendererClient client = client(List.of("http://10.0.0.1:8080"), 3);
        when(validateApi.validate(any(), any())).thenReturn(VALID);

        // WHEN
        RendererValidation result = client.validate(VALIDATE);

        // THEN
        assertThat(result.valid()).isTrue();
        assertThat(sleeps).isEmpty();
        assertThat(
                        meters.get("libreoutbox.renderer.calls")
                                .tag("operation", "validate")
                                .tag("outcome", "success")
                                .timer()
                                .count())
                .isEqualTo(1);
    }

    @Test
    void given_unreachableReplica_when_render_then_anotherReplicaIsTried() {
        // GIVEN
        RendererClient client = client(List.of("http://10.0.0.1:8080", "http://10.0.0.2:8080"), 3);
        RendererRenderResponse ok = new RendererRenderResponse(List.of());
        when(renderApi.render(any(), any()))
                .thenThrow(new ResourceAccessException("connection refused"))
                .thenReturn(ok);

        // WHEN
        RendererRenderResponse result = client.render(renderRequest());

        // THEN
        assertThat(result).isSameAs(ok);
        assertThat(sleeps).hasSize(1);
        verify(renderApi, times(2)).render(any(), any());
    }

    @Test
    void given_everyAttemptFails_when_validate_then_theRendererIsUnavailable() {
        // GIVEN
        RendererClient client = client(List.of("http://10.0.0.1:8080"), 3);
        when(validateApi.validate(any(), any()))
                .thenThrow(
                        new RendererException(
                                Kind.UNAVAILABLE, 500, "INTERNAL_ERROR", "m", null, null));

        // WHEN
        RendererException failure =
                catchThrowableOfType(RendererException.class, () -> client.validate(VALIDATE));

        // THEN
        assertThat(failure.kind()).isEqualTo(Kind.UNAVAILABLE);
        verify(validateApi, times(3)).validate(any(), any());
        assertThat(sleeps).hasSize(2);
    }

    @Test
    void given_repeatedFailures_when_calling_then_theCircuitOpensAndCallsStopReachingTheReplica() {
        // GIVEN
        RendererClient client = client(List.of("http://10.0.0.1:8080"), 1);
        when(validateApi.validate(any(), any())).thenThrow(new ResourceAccessException("timeout"));

        for (int call = 0; call < 3; call++) {
            var ignored =
                    catchThrowableOfType(RendererException.class, () -> client.validate(VALIDATE));
        }

        // WHEN
        RendererException failure =
                catchThrowableOfType(RendererException.class, () -> client.validate(VALIDATE));

        // THEN
        assertThat(failure.code()).isEqualTo(RendererClient.CIRCUIT_OPEN);
        assertThat(failure.retryAfter()).isEqualTo(Duration.ofSeconds(30));
        verify(validateApi, times(3)).validate(any(), any());
    }

    @Test
    void given_busySingleReplica_when_validate_then_retryAfterIsHonoured() {
        // GIVEN
        RendererClient client = client(List.of("http://10.0.0.1:8080"), 3);
        when(validateApi.validate(any(), any()))
                .thenThrow(busy(Duration.ofSeconds(2)))
                .thenReturn(VALID);

        // WHEN
        RendererValidation result = client.validate(VALIDATE);

        // THEN
        assertThat(result.valid()).isTrue();
        assertThat(sleeps).containsExactly(Duration.ofSeconds(2));
    }

    @Test
    void given_busyReplicaAskingForTooLong_when_validate_then_itGivesUpWithTheDelay() {
        // GIVEN
        RendererClient client = client(List.of("http://10.0.0.1:8080"), 3);
        when(validateApi.validate(any(), any())).thenThrow(busy(Duration.ofSeconds(60)));

        // WHEN
        RendererException failure =
                catchThrowableOfType(RendererException.class, () -> client.validate(VALIDATE));

        // THEN
        assertThat(failure.retryAfter()).isEqualTo(Duration.ofSeconds(60));
        assertThat(sleeps).isEmpty();
        verify(validateApi, times(1)).validate(any(), any());
    }

    @Test
    void given_answerAboutTheRequest_when_render_then_itIsNotRetried() {
        // GIVEN
        RendererClient client = client(List.of("http://10.0.0.1:8080", "http://10.0.0.2:8080"), 3);
        when(renderApi.render(any(), any()))
                .thenThrow(
                        new RendererException(
                                Kind.BATCH_FAILED, 422, "BATCH_TIMEOUT", "m", null, null));

        // WHEN
        RendererException failure =
                catchThrowableOfType(RendererException.class, () -> client.render(renderRequest()));

        // THEN
        assertThat(failure.kind()).isEqualTo(Kind.BATCH_FAILED);
        verify(renderApi, times(1)).render(any(), any());
    }

    @Test
    void given_interruptedWait_when_validate_then_theCallEndsAsUnavailable() {
        // GIVEN
        RendererClient client =
                new RendererClient(
                        validateApi,
                        renderApi,
                        endpoints(List.of("http://10.0.0.1:8080")),
                        properties(3),
                        duration -> {
                            throw new InterruptedException();
                        },
                        meters);
        when(validateApi.validate(any(UriBuilderFactory.class), any()))
                .thenThrow(new ResourceAccessException("down"));

        // WHEN
        RendererException failure =
                catchThrowableOfType(RendererException.class, () -> client.validate(VALIDATE));

        // THEN
        assertThat(failure.kind()).isEqualTo(Kind.UNAVAILABLE);
        assertThat(Thread.interrupted()).isTrue();
    }

    private RendererClient client(List<String> urls, int attempts) {
        return new RendererClient(
                validateApi, renderApi, endpoints(urls), properties(attempts), sleeps::add, meters);
    }

    private RendererEndpoints endpoints(List<String> urls) {
        return new RendererEndpoints(
                urls.stream().map(URI::create).toList(),
                Duration.ofSeconds(30),
                clock,
                host -> {
                    throw new AssertionError("IP literals are not resolved");
                },
                url -> new CircuitBreaker(3, Duration.ofSeconds(30), clock));
    }

    private static RendererProperties properties(int attempts) {
        return new RendererProperties(
                List.of(URI.create("http://10.0.0.1:8080")),
                null,
                Duration.ofSeconds(1),
                Duration.ofSeconds(10),
                Duration.ofSeconds(15),
                500,
                8_388_608,
                attempts,
                Duration.ofMillis(100),
                Duration.ofSeconds(5),
                3,
                Duration.ofSeconds(30),
                Duration.ofSeconds(30),
                Duration.ofSeconds(30),
                Duration.ofSeconds(10));
    }

    private static RendererException busy(Duration retryAfter) {
        return new RendererException(Kind.UNAVAILABLE, 503, "RENDERER_BUSY", "m", retryAfter, null);
    }

    private static RendererRenderRequest renderRequest() {
        return new RendererRenderRequest(
                new RendererTemplate("s", null, "<p>h</p>", null), Map.of(), List.of());
    }
}
