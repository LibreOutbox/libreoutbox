// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.support;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;

/**
 * A WireMock stand-in for the Brevo API shared by every integration test, so the Brevo base URL is
 * part of the one shared application context instead of creating another one.
 */
public final class BrevoStub {
    private static WireMockServer server;

    private BrevoStub() {}

    public static synchronized WireMockServer server() {
        if (server == null) {
            server = new WireMockServer(WireMockConfiguration.options().dynamicPort());
            server.start();
        }

        return server;
    }

    public static String baseUrl() {
        return server().baseUrl() + "/v3";
    }
}
