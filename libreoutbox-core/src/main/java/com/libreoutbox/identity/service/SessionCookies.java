// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.web.ApiPaths;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

/**
 * The session cookie: {@code HttpOnly} (no JavaScript access), {@code Secure} (HTTPS only,
 * configurable for local development) and {@code SameSite=Lax} (not sent on cross-site subrequests;
 * CSRF tokens protect the rest).
 *
 * <p>A new {@code XSRF-TOKEN} is issued whenever a session starts or ends; it stays the same for
 * every other request of the session.
 */
@Component
@RequiredArgsConstructor
public class SessionCookies {
    public static final String NAME = "LO_SESSION";

    private final LibreOutboxProperties properties;
    private final CsrfTokenRepository csrfTokens;

    public void write(HttpServletRequest request, HttpServletResponse response, String token) {
        response.addHeader(
                HttpHeaders.SET_COOKIE,
                cookie(token, properties.identity().sessionTtl()).toString());
        rotateCsrfToken(request, response);
    }

    public void clear(HttpServletRequest request, HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString());
        rotateCsrfToken(request, response);
    }

    public static String read(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();

        if (cookies == null) {
            return null;
        }

        for (Cookie cookie : cookies) {
            if (NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }

        return null;
    }

    private void rotateCsrfToken(HttpServletRequest request, HttpServletResponse response) {
        csrfTokens.saveToken(csrfTokens.generateToken(request), request, response);
    }

    private ResponseCookie cookie(String value, Duration maxAge) {
        String domain = properties.security().cookieDomain();

        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(properties.identity().secureCookies())
                .sameSite("Lax")
                .path(ApiPaths.API)
                .domain(domain == null || domain.isBlank() ? null : domain)
                .maxAge(maxAge)
                .build();
    }
}
