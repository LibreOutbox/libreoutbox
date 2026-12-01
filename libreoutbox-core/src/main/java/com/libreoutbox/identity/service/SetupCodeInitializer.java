// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Prepares the setup code once the application is ready, so the banner is the last start-up line.
 * Only API nodes do this: they serve the setup endpoint.
 */
@Component
@ConditionalOnNodeRole(NodeRole.API)
@RequiredArgsConstructor
public class SetupCodeInitializer {
    private final SetupCodeService codes;

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        codes.initialize();
    }
}
