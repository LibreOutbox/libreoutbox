// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.support;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;

/** A WireMock stand-in for the Resend API shared by every integration test (see BrevoStub). */
public final class ResendStub {
    private static WireMockServer server;

    private ResendStub() {}

    public static synchronized WireMockServer server() {
        if (server == null) {
            server = new WireMockServer(WireMockConfiguration.options().dynamicPort());
            server.start();
        }

        return server;
    }

    public static String baseUrl() {
        return server().baseUrl();
    }
}
