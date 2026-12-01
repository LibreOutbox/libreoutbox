// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.config;

/**
 * What a LibreOutbox node does ({@code libreoutbox.roles}). Every node runs the same image; a
 * single-node installation has all roles, larger ones run API replicas and worker replicas
 * separately and scale workers on queue depth.
 */
public enum NodeRole {
    /** Serves the HTTP API under {@code /api}. */
    API,

    /** Runs background consumers: the delivery queue, sequence runs and campaign dispatch. */
    WORKER,

    /** Runs the clustered Quartz scheduler that executes periodic and scheduled jobs. */
    SCHEDULER
}
