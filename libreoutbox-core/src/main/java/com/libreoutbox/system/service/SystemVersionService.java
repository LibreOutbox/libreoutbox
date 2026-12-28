// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.system.service;

import com.libreoutbox.system.api.dto.ComponentVersionResponse;
import com.libreoutbox.system.api.dto.SystemVersionsResponse;
import com.libreoutbox.system.config.VersionProperties;
import com.libreoutbox.system.model.LatestReleases;
import com.libreoutbox.system.model.Release;
import com.libreoutbox.system.model.SystemComponent;
import com.libreoutbox.templates.service.RendererVersionService;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Service;

/** The running and the latest version of each component. */
@Service
@RequiredArgsConstructor
public class SystemVersionService {
    private final VersionProperties properties;
    private final ObjectProvider<BuildProperties> build;
    private final RendererVersionService rendererVersions;
    private final LatestReleaseService latestReleases;

    public SystemVersionsResponse versions() {
        if (!properties.enabled()) {
            return new SystemVersionsResponse(false, false, null, List.of());
        }

        LatestReleases latest = latestReleases.latest();
        List<ComponentVersionResponse> components =
                Arrays.stream(SystemComponent.values())
                        .map(component -> toResponse(component, latest))
                        .toList();

        return new SystemVersionsResponse(
                true, properties.updateCheck(), latest.checkedAt(), components);
    }

    private ComponentVersionResponse toResponse(SystemComponent component, LatestReleases latest) {
        Release release = latest.releases().get(component);
        List<String> running = running(component);

        if (release == null) {
            return new ComponentVersionResponse(component, running, null, null, null);
        }

        return new ComponentVersionResponse(
                component,
                running,
                release.latest(),
                release.releaseUrl(),
                release.minimumSecure());
    }

    private List<String> running(SystemComponent component) {
        return switch (component) {
            case SERVER ->
                    build.stream()
                            .map(BuildProperties::getVersion)
                            .filter(version -> version != null)
                            .toList();
            case RENDERER -> rendererVersions.running();
            case DASHBOARD -> List.of();
        };
    }
}
