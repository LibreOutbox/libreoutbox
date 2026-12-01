// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.libreoutbox.templates.config.RendererProperties;
import com.libreoutbox.templates.engine.BatchRenderer;
import com.libreoutbox.templates.engine.CircuitBreaker;
import com.libreoutbox.templates.engine.RendererApi;
import com.libreoutbox.templates.engine.RendererApiFactory;
import com.libreoutbox.templates.engine.RendererClient;
import com.libreoutbox.templates.engine.RendererEndpoints;
import com.libreoutbox.templates.engine.RendererException;
import com.libreoutbox.templates.engine.RendererException.Kind;
import com.libreoutbox.templates.engine.RendererHealthIndicator;
import com.libreoutbox.templates.model.RendererItem;
import com.libreoutbox.templates.model.RendererItemResult;
import com.libreoutbox.templates.model.RendererTemplate;
import com.libreoutbox.templates.model.RendererValidateRequest;
import com.libreoutbox.templates.model.RendererValidation;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Status;

/**
 * Failure modes of the renderer client against stand-in replicas (WireMock): timeouts, busy
 * replicas with {@code Retry-After}, batch splitting, the circuit breaker, authentication and
 * health. The happy path runs against the real renderer in the other integration tests.
 */
class RendererClientFailureIntegrationTest {
    private static final String TOKEN = "t".repeat(40);
    private static final RendererValidateRequest VALIDATE =
            new RendererValidateRequest(
                    new RendererTemplate("s", null, "<p>x</p>", null), Map.of());
    private static final String VALID =
            "{\"valid\":true,\"errors\":[],\"variables\":[\"a\"],\"partials\":[]}";

    /** Echoes every request item as rendered. */
    private static final String ECHO =
            "{\"items\":[{{#each (jsonPath request.body '$.items') as |item|}}{{#unless @first}},"
                    + "{{/unless}}{\"id\":\"{{item.id}}\",\"status\":\"OK\",\"output\":"
                    + "{\"subject\":\"s\",\"html\":\"<p>x</p>\"},\"warnings\":[]}{{/each}}]}";

    private final WireMockServer first = server();
    private final WireMockServer second = server();
    private final List<Duration> sleeps = new ArrayList<>();

    @BeforeEach
    void start() {
        first.start();
        second.start();
    }

    @AfterEach
    void stop() {
        first.stop();
        second.stop();
    }

    @Test
    void given_slowReplica_when_validate_then_theCallTimesOutAndAnotherReplicaAnswers() {
        // GIVEN
        first.stubFor(
                post("/v1/validate").willReturn(aResponse().withFixedDelay(2_000).withBody(VALID)));
        second.stubFor(post("/v1/validate").willReturn(json(200, VALID)));
        RendererClient client = client(List.of(first, second), 2, 5);

        // WHEN
        List<RendererValidation> results =
                Stream.of(1, 2).map(attempt -> client.validate(VALIDATE)).toList();

        // THEN
        assertThat(results).allMatch(RendererValidation::valid);
        assertThat(
                        second.countRequestsMatching(
                                        postRequestedFor(urlEqualTo("/v1/validate")).build())
                                .getCount())
                .isEqualTo(2);
    }

    @Test
    void given_busyReplica_when_validate_then_retryAfterIsWaitedForAndTheCallSucceeds() {
        // GIVEN
        first.stubFor(
                post("/v1/validate")
                        .inScenario("busy")
                        .whenScenarioStateIs(Scenario.STARTED)
                        .willReturn(
                                json(
                                                503,
                                                "{\"error\":{\"code\":\"RENDERER_BUSY\",\"message\":\"m\"}}")
                                        .withHeader("Retry-After", "1"))
                        .willSetStateTo("free"));
        first.stubFor(
                post("/v1/validate")
                        .inScenario("busy")
                        .whenScenarioStateIs("free")
                        .willReturn(json(200, VALID)));
        RendererClient client = client(List.of(first), 3, 5);

        // WHEN
        RendererValidation result = client.validate(VALIDATE);

        // THEN
        assertThat(result.variables()).containsExactly("a");
        assertThat(sleeps).containsExactly(Duration.ofSeconds(1));
    }

    @Test
    void given_batchTimeoutForOneRecipient_when_render_then_theBatchIsSplitAroundIt() {
        // GIVEN
        first.stubFor(
                post("/v1/render")
                        .atPriority(1)
                        .withRequestBody(containing("\"id\":\"bad\""))
                        .willReturn(
                                json(
                                        422,
                                        "{\"error\":{\"code\":\"BATCH_TIMEOUT\",\"message\":\"m\"}}")));
        first.stubFor(
                post("/v1/render")
                        .atPriority(2)
                        .willReturn(json(200, ECHO).withTransformers("response-template")));
        BatchRenderer renderer =
                new BatchRenderer(
                        client(List.of(first), 1, 5), 500, 1_000_000, new SimpleMeterRegistry());
        List<RendererItem> items =
                Stream.of("a", "bad", "c", "d").map(id -> new RendererItem(id, "{}")).toList();

        // WHEN
        List<RendererItemResult> results =
                renderer.render(new RendererTemplate("s", null, "<p>x</p>", null), Map.of(), items);

        // THEN
        assertThat(results)
                .extracting(RendererItemResult::id)
                .containsExactly("a", "bad", "c", "d");
        assertThat(results)
                .extracting(RendererItemResult::succeeded)
                .containsExactly(true, false, true, true);
        assertThat(results.get(1).error().code()).isEqualTo("BATCH_TIMEOUT");
    }

    @Test
    void given_failingReplica_when_calledRepeatedly_then_theCircuitOpensAndStopsCallingIt() {
        // GIVEN
        first.stubFor(
                post("/v1/validate")
                        .willReturn(
                                json(
                                        500,
                                        "{\"error\":{\"code\":\"INTERNAL_ERROR\",\"message\":\"m\"}}")));
        RendererClient client = client(List.of(first), 1, 2);

        // WHEN
        List<String> codes =
                Stream.of(1, 2, 3)
                        .map(call ->
                                catchThrowableOfType(
                                                RendererException.class,
                                                () -> client.validate(VALIDATE))
                                        .code())
                        .toList();

        // THEN
        assertThat(codes)
                .containsExactly("INTERNAL_ERROR", "INTERNAL_ERROR", "RENDERER_CIRCUIT_OPEN");
        assertThat(first.getAllServeEvents()).hasSize(2);
    }

    @Test
    void given_token_when_validate_then_itIsSentAndARefusalIsNotRetried() {
        // GIVEN
        first.stubFor(
                post("/v1/validate")
                        .withHeader("Authorization", equalTo("Bearer " + TOKEN))
                        .willReturn(json(200, VALID)));
        second.stubFor(
                post("/v1/validate")
                        .willReturn(
                                json(
                                        401,
                                        "{\"error\":{\"code\":\"UNAUTHENTICATED\",\"message\":\"m\"}}")));

        // WHEN
        RendererValidation accepted = client(List.of(first), 3, 5).validate(VALIDATE);
        RendererException refused =
                catchThrowableOfType(
                        RendererException.class,
                        () -> client(List.of(second), 3, 5, null).validate(VALIDATE));

        // THEN
        assertThat(accepted.valid()).isTrue();
        assertThat(refused.kind()).isEqualTo(Kind.REJECTED);
        assertThat(second.getAllServeEvents()).hasSize(1);
    }

    @Test
    void given_replicas_when_health_then_upWhileOneIsReady() {
        // GIVEN
        first.stubFor(get("/health/ready").willReturn(json(503, "{\"status\":\"DOWN\"}")));
        second.stubFor(get("/health/ready").willReturn(json(200, "{\"status\":\"UP\"}")));
        RendererEndpoints both = endpoints(List.of(first, second), 5);
        RendererEndpoints down = endpoints(List.of(first), 5);

        // WHEN
        RendererHealthIndicator upIndicator = health(both);
        RendererHealthIndicator downIndicator = health(down);

        // THEN
        assertThat(upIndicator.health().getStatus()).isEqualTo(Status.UP);
        assertThat(upIndicator.health().getDetails())
                .containsEntry("ready", 1L)
                .containsEntry("replicas", 2);
        assertThat(downIndicator.health().getStatus()).isEqualTo(Status.DOWN);
    }

    private RendererHealthIndicator health(RendererEndpoints endpoints) {
        return new RendererHealthIndicator(
                api(Duration.ofSeconds(1), null),
                endpoints,
                Clock.systemUTC(),
                Duration.ofSeconds(10));
    }

    private RendererClient client(List<WireMockServer> replicas, int attempts, int threshold) {
        return client(replicas, attempts, threshold, "Bearer " + TOKEN);
    }

    private RendererClient client(
            List<WireMockServer> replicas, int attempts, int threshold, String authorization) {
        RendererApi api = api(Duration.ofMillis(500), authorization);

        return new RendererClient(
                api,
                api,
                endpoints(replicas, threshold),
                properties(attempts),
                sleeps::add,
                new SimpleMeterRegistry());
    }

    private static RendererApi api(Duration readTimeout, String authorization) {
        HttpClient http = RendererApiFactory.httpClient(Duration.ofSeconds(1));

        return RendererApiFactory.create(
                http, readTimeout, authorization, ObservationRegistry.NOOP);
    }

    private static RendererEndpoints endpoints(List<WireMockServer> replicas, int threshold) {
        Clock clock = Clock.systemUTC();

        return new RendererEndpoints(
                replicas.stream()
                        .map(server -> URI.create("http://127.0.0.1:" + server.port()))
                        .toList(),
                Duration.ofMinutes(1),
                clock,
                host -> {
                    throw new AssertionError("not resolved");
                },
                url -> new CircuitBreaker(threshold, Duration.ofMinutes(1), clock));
    }

    private static RendererProperties properties(int attempts) {
        return new RendererProperties(
                List.of(URI.create("http://127.0.0.1")),
                null,
                Duration.ofSeconds(1),
                Duration.ofMillis(500),
                Duration.ofMillis(500),
                500,
                8_388_608,
                attempts,
                Duration.ZERO,
                Duration.ofSeconds(5),
                5,
                Duration.ofMinutes(1),
                Duration.ofMinutes(1),
                Duration.ofSeconds(30),
                Duration.ofSeconds(10));
    }

    private static ResponseDefinitionBuilder json(int status, String body) {
        return aResponse()
                .withStatus(status)
                .withHeader("Content-Type", "application/json")
                .withBody(body);
    }

    private static WireMockServer server() {
        return new WireMockServer(WireMockConfiguration.options().dynamicPort());
    }
}
