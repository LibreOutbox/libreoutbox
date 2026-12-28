// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.system.service;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.libreoutbox.system.config.VersionConfiguration;
import com.libreoutbox.system.config.VersionProperties;
import com.libreoutbox.system.model.LatestReleases;
import com.libreoutbox.system.model.Release;
import com.libreoutbox.system.model.SystemComponent;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class LatestReleaseServiceTest {
    private static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");
    private static final String PATH = "/versions.json";
    private static final String SERVER_RELEASE =
            """
            {"components": {"server": {"latest": "2.5.0",
              "releaseUrl": "https://example.com/v2.5.0", "minimumSecure": "2.4.1", "added": 1}}}
            """;

    private final WireMockServer site = new WireMockServer(wireMockConfig().dynamicPort());
    private final Clock clock = mock(Clock.class);

    @BeforeEach
    void start() {
        site.start();
        when(clock.instant()).thenReturn(NOW);
    }

    @AfterEach
    void stop() {
        site.stop();
    }

    @Test
    void given_publishedReleases_when_latest_then_theyAreFetchedWithoutNamingAVersion() {
        // GIVEN
        site.stubFor(get(PATH).willReturn(okJson(SERVER_RELEASE)));

        // WHEN
        LatestReleases latest = service(true, true).latest();

        // THEN
        assertThat(latest.checkedAt()).isEqualTo(NOW);
        assertThat(latest.releases())
                .containsOnlyKeys(SystemComponent.SERVER)
                .containsValue(new Release("2.5.0", "https://example.com/v2.5.0", "2.4.1"));
        site.verify(
                getRequestedFor(urlEqualTo(PATH)).withHeader("User-Agent", equalTo("LibreOutbox")));
    }

    @ParameterizedTest
    @CsvSource({"false,true", "true,false", "false,false"})
    void given_versionsOrCheckTurnedOff_when_latest_then_nothingIsFetched(
            boolean enabled, boolean updateCheck) {
        // GIVEN
        site.stubFor(get(PATH).willReturn(okJson(SERVER_RELEASE)));

        // WHEN
        LatestReleases latest = service(enabled, updateCheck).latest();

        // THEN
        assertThat(latest).isEqualTo(LatestReleases.NONE);
        site.verify(0, getRequestedFor(urlEqualTo(PATH)));
    }

    @Test
    void given_fetchedReleases_when_latest_then_theyAreFetchedAgainOnlyAfterADay() {
        // GIVEN
        site.stubFor(get(PATH).willReturn(okJson(SERVER_RELEASE)));
        LatestReleaseService service = service(true, true);
        service.latest();

        // WHEN
        when(clock.instant()).thenReturn(NOW.plus(Duration.ofHours(23)));
        service.latest();
        site.verify(1, getRequestedFor(urlEqualTo(PATH)));
        when(clock.instant()).thenReturn(NOW.plus(Duration.ofDays(1)));
        service.latest();

        // THEN
        site.verify(2, getRequestedFor(urlEqualTo(PATH)));
    }

    @Test
    void given_failingSite_when_latest_then_knownReleasesAreKeptAndRetriedAfterAnHour() {
        // GIVEN
        site.stubFor(get(PATH).willReturn(okJson(SERVER_RELEASE)));
        LatestReleaseService service = service(true, true);
        service.latest();
        site.stubFor(get(PATH).willReturn(serverError()));

        // WHEN
        when(clock.instant()).thenReturn(NOW.plus(Duration.ofDays(1)));
        LatestReleases failed = service.latest();
        service.latest();
        site.verify(2, getRequestedFor(urlEqualTo(PATH)));
        when(clock.instant()).thenReturn(NOW.plus(Duration.ofHours(25)));
        service.latest();

        // THEN
        assertThat(failed.checkedAt()).isEqualTo(NOW);
        assertThat(failed.releases()).containsOnlyKeys(SystemComponent.SERVER);
        site.verify(3, getRequestedFor(urlEqualTo(PATH)));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"latest\": \"v2\", \"releaseUrl\": \"https://a.b\"}",
                "{\"latest\": \"2.5.0\"}",
                "{\"latest\": \"2.5.0\", \"releaseUrl\": \"javascript:x\"}",
                "{\"latest\": \"2.5.0\", \"releaseUrl\": \"https://a.b\", \"minimumSecure\": \"x\"}",
                "null"
            })
    void given_malformedRelease_when_latest_then_itIsLeftOut(String release) {
        // GIVEN
        String body = "{\"components\": {\"other\": {}, \"server\": " + release + "}}";
        site.stubFor(get(PATH).willReturn(okJson(body)));

        // WHEN
        LatestReleases latest = service(true, true).latest();

        // THEN
        assertThat(latest.releases()).isEmpty();
        assertThat(latest.checkedAt()).isEqualTo(NOW);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "[]", "not json"})
    void given_unreadableDocument_when_latest_then_nothingIsKnown(String body) {
        // GIVEN
        site.stubFor(get(PATH).willReturn(okJson(body)));

        // WHEN
        LatestReleases latest = service(true, true).latest();

        // THEN
        assertThat(latest).isEqualTo(LatestReleases.NONE);
    }

    private LatestReleaseService service(boolean enabled, boolean updateCheck) {
        String url = site.baseUrl() + PATH;

        return new LatestReleaseService(
                VersionConfiguration.createApi(url),
                new VersionProperties(enabled, updateCheck, url),
                clock);
    }
}
