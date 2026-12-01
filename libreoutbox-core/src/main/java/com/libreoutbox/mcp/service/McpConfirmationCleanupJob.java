// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.service;

import com.libreoutbox.common.scheduling.PeriodicJob;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Deletes expired MCP confirmations hourly. */
@Component
@RequiredArgsConstructor
public class McpConfirmationCleanupJob implements PeriodicJob {
    private final CampaignLaunchConfirmations confirmations;

    @Override
    public String name() {
        return "mcp.confirmation-cleanup";
    }

    @Override
    public Duration interval() {
        return Duration.ofHours(1);
    }

    @Override
    public void run() {
        confirmations.deleteExpired();
    }
}
