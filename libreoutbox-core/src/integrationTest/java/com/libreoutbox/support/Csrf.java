// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.support;

import jakarta.servlet.http.Cookie;
import java.util.Arrays;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Real double-submit CSRF for integration tests: sends the same value as the {@code XSRF-TOKEN}
 * cookie and the {@code X-XSRF-TOKEN} header, exactly like the dashboard does. (Spring Security's
 * own test helper replaces the token repository, which would hide misconfiguration.)
 */
public final class Csrf {
    public static final String TOKEN = "integration-test-csrf-token";

    private Csrf() {}

    public static RequestPostProcessor csrf() {
        return request -> {
            Cookie[] existing = request.getCookies();
            Cookie[] cookies =
                    existing == null ? new Cookie[1] : Arrays.copyOf(existing, existing.length + 1);
            cookies[cookies.length - 1] = new Cookie("XSRF-TOKEN", TOKEN);
            request.setCookies(cookies);
            request.addHeader("X-XSRF-TOKEN", TOKEN);

            return request;
        };
    }
}
