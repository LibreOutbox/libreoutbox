// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.libreoutbox.system.api.dto.ComponentVersionResponse;
import com.libreoutbox.system.api.dto.SystemVersionsResponse;
import com.libreoutbox.system.config.VersionProperties;
import com.libreoutbox.system.model.LatestReleases;
import com.libreoutbox.system.model.Release;
import com.libreoutbox.system.model.SystemComponent;
import com.libreoutbox.templates.service.RendererVersionService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.info.BuildProperties;

class SystemVersionServiceTest {
    private static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");

    private final RendererVersionService renderer = mock(RendererVersionService.class);
    private final LatestReleaseService latest = mock(LatestReleaseService.class);

    @Test
    void given_versionsTurnedOff_when_versions_then_nothingIsReportedOrAsked() {
        // GIVEN
        SystemVersionService service = service(false, "2.4.1");

        // WHEN
        SystemVersionsResponse response = service.versions();

        // THEN
        assertThat(response).isEqualTo(new SystemVersionsResponse(false, false, null, List.of()));
        verifyNoInteractions(renderer, latest);
    }

    @Test
    void given_knownReleases_when_versions_then_runningAndLatestAreReported() {
        // GIVEN
        when(renderer.running()).thenReturn(List.of("1.0.4"));
        Release release = new Release("2.5.0", "https://a.b", "2.4.0");
        when(latest.latest())
                .thenReturn(new LatestReleases(Map.of(SystemComponent.SERVER, release), NOW));

        // WHEN
        SystemVersionsResponse response = service(true, "2.4.1").versions();

        // THEN
        assertThat(response.updatesCheckedAt()).isEqualTo(NOW);
        assertThat(response.components())
                .containsExactly(
                        new ComponentVersionResponse(
                                SystemComponent.SERVER,
                                List.of("2.4.1"),
                                "2.5.0",
                                "https://a.b",
                                "2.4.0"),
                        new ComponentVersionResponse(
                                SystemComponent.DASHBOARD, List.of(), null, null, null),
                        new ComponentVersionResponse(
                                SystemComponent.RENDERER, List.of("1.0.4"), null, null, null));
    }

    @Test
    void given_buildWithoutVersion_when_versions_then_serverVersionIsUnknown() {
        // GIVEN
        when(latest.latest()).thenReturn(LatestReleases.NONE);

        // WHEN
        SystemVersionsResponse response = service(true, null).versions();

        // THEN
        assertThat(response.components().getFirst().running()).isEmpty();
    }

    private SystemVersionService service(boolean enabled, String version) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();

        if (version != null) {
            Properties build = new Properties();
            build.setProperty("version", version);
            beans.addBean("buildProperties", new BuildProperties(build));
        }

        return new SystemVersionService(
                new VersionProperties(enabled, true, "https://example.com/versions.json"),
                beans.getBeanProvider(BuildProperties.class),
                renderer,
                latest);
    }
}
