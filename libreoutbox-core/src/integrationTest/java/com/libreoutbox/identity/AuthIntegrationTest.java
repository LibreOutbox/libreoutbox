// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity;

import static com.libreoutbox.support.Csrf.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class AuthIntegrationTest extends IntegrationTest {

    @Test
    void given_validCredentials_when_login_then_sessionCookieGrantsAccessToMe() throws Exception {
        // GIVEN
        api.setup("owner@example.com");

        // WHEN
        Api.Session session = api.login("OWNER@example.com", Api.PASSWORD);

        // THEN
        mvc.perform(get("/api/v1/auth/me").cookie(session.cookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value("owner@example.com"));
    }

    @Test
    void given_wrongPasswordOrUnknownEmail_when_login_then_sameUnauthenticatedError()
            throws Exception {
        // GIVEN
        api.setup("owner@example.com");

        // WHEN
        var wrongPassword = login("owner@example.com", "wrong-password-123");
        var unknownEmail = login("nobody@example.com", "wrong-password-123");

        // THEN
        wrongPassword
                .andExpect(status().isUnauthorized())
                .andExpect(
                        jsonPath("$.error.message").value("The email or password is incorrect."));
        unknownEmail
                .andExpect(status().isUnauthorized())
                .andExpect(
                        jsonPath("$.error.message").value("The email or password is incorrect."));
    }

    @Test
    void given_repeatedFailures_when_login_then_accountIsThrottledEvenWithCorrectPassword()
            throws Exception {
        // GIVEN
        api.setup("owner@example.com");

        for (int attempt = 0; attempt < 5; attempt++) {
            login("owner@example.com", "wrong-password-123");
        }

        // WHEN
        var result = login("owner@example.com", Api.PASSWORD);

        // THEN
        result.andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("RATE_LIMITED"));
    }

    @Test
    void given_session_when_logout_then_sessionIsRevoked() throws Exception {
        // GIVEN
        Api.Session session = api.setup("owner@example.com");

        // WHEN
        mvc.perform(post("/api/v1/auth/logout").with(csrf()).cookie(session.cookie()))
                .andExpect(status().isNoContent());

        // THEN
        mvc.perform(get("/api/v1/auth/me").cookie(session.cookie()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void given_noSession_when_me_then_unauthenticated() throws Exception {
        // WHEN
        var result = mvc.perform(get("/api/v1/auth/me"));

        // THEN
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    }

    @Test
    void given_twoSessions_when_changePassword_then_otherSessionIsRevokedAndNewPasswordWorks()
            throws Exception {
        // GIVEN
        Api.Session first = api.setup("owner@example.com");
        Api.Session second = api.login("owner@example.com", Api.PASSWORD);
        String body =
                Json.write(
                        Map.of(
                                "currentPassword",
                                Api.PASSWORD,
                                "newPassword",
                                "a-brand-new-passphrase"));

        // WHEN
        mvc.perform(first.post("/api/v1/auth/password").content(body))
                .andExpect(status().isNoContent());

        // THEN
        mvc.perform(get("/api/v1/auth/me").cookie(first.cookie())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/me").cookie(second.cookie()))
                .andExpect(status().isUnauthorized());
        login("owner@example.com", "a-brand-new-passphrase").andExpect(status().isOk());
    }

    @Test
    void given_wrongCurrentPassword_when_changePassword_then_fieldError() throws Exception {
        // GIVEN
        Api.Session session = api.setup("owner@example.com");
        String body =
                Json.write(
                        Map.of(
                                "currentPassword",
                                "not-my-password",
                                "newPassword",
                                "a-brand-new-passphrase"));

        // WHEN
        var result = mvc.perform(session.post("/api/v1/auth/password").content(body));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("currentPassword"));
    }

    @Test
    void given_repeatedWrongCurrentPasswords_when_changePassword_then_rateLimited()
            throws Exception {
        // GIVEN
        Api.Session session = api.setup("owner@example.com");
        String wrong =
                Json.write(
                        Map.of(
                                "currentPassword",
                                "not-my-password",
                                "newPassword",
                                "a-brand-new-passphrase"));

        for (int attempt = 0; attempt < 5; attempt++) {
            mvc.perform(session.post("/api/v1/auth/password").content(wrong));
        }

        String correct =
                Json.write(
                        Map.of(
                                "currentPassword",
                                Api.PASSWORD,
                                "newPassword",
                                "a-brand-new-passphrase"));

        // WHEN
        var result = mvc.perform(session.post("/api/v1/auth/password").content(correct));

        // THEN
        result.andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("RATE_LIMITED"));
    }

    @Test
    void given_signupDisabled_when_signup_then_forbidden() throws Exception {
        // GIVEN
        api.setup("owner@example.com");
        String body =
                Json.write(
                        Map.of(
                                "email",
                                "new@example.com",
                                "password",
                                Api.PASSWORD,
                                "displayName",
                                "New"));

        // WHEN
        var result =
                mvc.perform(
                        post("/api/v1/auth/signup")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body));

        // THEN
        result.andExpect(status().isForbidden());
    }

    @Test
    void given_anonymous_when_csrfEndpoint_then_cookieIsIssued() throws Exception {
        // WHEN
        var result = mvc.perform(get("/api/v1/auth/csrf"));

        // THEN
        result.andExpect(status().isNoContent()).andExpect(cookie().exists("XSRF-TOKEN"));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(
                post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(Json.write(Map.of("email", email, "password", password))));
    }
}
