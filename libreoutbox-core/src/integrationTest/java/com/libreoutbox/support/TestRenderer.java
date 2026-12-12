// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.support;

import com.github.dockerjava.api.model.Capability;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/**
 * The real renderer service shared by every integration test (one container per test run, like the
 * PostgreSQL container). The image is {@code libreoutbox-renderer:local} unless the {@code
 * libreoutbox.test.renderer-image} system property names another one: build it from the release CI
 * uses with {@code docker build -t libreoutbox-renderer:local .github/renderer}, or from the
 * renderer repository with {@code docker build -t libreoutbox-renderer:local .}. It runs hardened
 * as in production: read-only root file system, no capabilities.
 */
public final class TestRenderer {
    private static final String IMAGE =
            System.getProperty("libreoutbox.test.renderer-image", "libreoutbox-renderer:local");
    private static final int PORT = 8090;

    private static GenericContainer<?> renderer;

    private TestRenderer() {}

    public static String url() {
        GenericContainer<?> container = container();

        return "http://" + container.getHost() + ":" + container.getMappedPort(PORT);
    }

    private static synchronized GenericContainer<?> container() {
        if (renderer == null) {
            GenericContainer<?> container =
                    new GenericContainer<>(DockerImageName.parse(IMAGE))
                            .withExposedPorts(PORT)
                            .withEnv("LIBREOUTBOX_RENDERER_MAX_CONCURRENCY", "2")
                            .withEnv("LIBREOUTBOX_RENDERER_WARM_PROCESSES", "2")
                            .withEnv("LIBREOUTBOX_RENDERER_LOG_LEVEL", "warn")
                            .withCreateContainerCmdModifier(command ->
                                    command.getHostConfig()
                                            .withReadonlyRootfs(true)
                                            .withCapDrop(Capability.ALL))
                            .waitingFor(Wait.forHttp("/health/ready").forStatusCode(200));
            container.start();
            renderer = container;
        }

        return renderer;
    }
}
