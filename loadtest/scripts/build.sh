#!/usr/bin/env bash
# SPDX-License-Identifier: AGPL-3.0-only
# Copyright (C) 2026 The LibreOutbox Authors
#
# Builds what the load-test stack runs: the server's boot jar (in Docker, nothing installed on the
# host) and the renderer image from a checkout of libreoutbox-renderer next to this repository
# (RENDERER_DIR to override).
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
renderer_dir="${RENDERER_DIR:-${root}/../libreoutbox-renderer}"

docker run --rm -v "${root}:/workspace" -w /workspace \
    -v libreoutbox-gradle-cache:/root/.gradle --memory=1800m \
    -e GRADLE_OPTS="-Dorg.gradle.daemon=false -Xmx512m" \
    eclipse-temurin:25-jdk ./gradlew --no-daemon --console=plain :libreoutbox-server:bootJar

docker build -t libreoutbox-renderer:loadtest "${renderer_dir}"
