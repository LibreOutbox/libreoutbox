// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.security;

import static com.libreoutbox.support.Csrf.csrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Csrf;
import com.libreoutbox.support.IntegrationTest;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The XSRF-TOKEN cookie stays stable for the whole session and changes only when a session starts
 * or ends, so concurrent dashboard requests never race on a rotated token.
 */
class CsrfIntegrationTest extends IntegrationTest {
    private static final String COOKIE = "XSRF-TOKEN";

    @Test
    void given_noCookie_when_csrfEndpoint_then_tokenIssuedOnce() throws Exception {
        // WHEN
        MockHttpServletResponse response =
                mvc.perform(get("/api/v1/auth/csrf")).andReturn().getResponse();

        // THEN
        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(xsrfCookies(response)).hasSize(1);
        assertThat(response.getCookie(COOKIE).getValue()).isNotBlank();
    }

    @Test
    void given_existingCookie_when_csrfEndpoint_then_tokenKept() throws Exception {
        // WHEN
        MockHttpServletResponse response =
                mvc.perform(get("/api/v1/auth/csrf").cookie(new Cookie(COOKIE, Csrf.TOKEN)))
                        .andReturn()
                        .getResponse();

        // THEN
        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(xsrfCookies(response)).isEmpty();
    }

    @Test
    void given_signedInSession_when_safeAndUnsafeRequests_then_tokenNotRotated() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        MockHttpServletResponse read =
                mvc.perform(owner.get("/api/v1/auth/me").with(csrf())).andReturn().getResponse();
        MockHttpServletResponse write =
                mvc.perform(owner.patch("/api/v1/auth/me").content("{\"displayName\":\"Owner\"}"))
                        .andReturn()
                        .getResponse();

        // THEN
        assertThat(read.getStatus()).isEqualTo(200);
        assertThat(write.getStatus()).isEqualTo(200);
        assertThat(xsrfCookies(read)).isEmpty();
        assertThat(xsrfCookies(write)).isEmpty();
    }

    @Test
    void given_signedInSession_when_requesting_then_noHttpSessionCreated() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        var result =
                mvc.perform(owner.patch("/api/v1/auth/me").content("{\"displayName\":\"Owner\"}"))
                        .andReturn();

        // THEN
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    void given_openApiDocument_when_csrfEndpointDocumented_then_noParameters() throws Exception {
        // WHEN
        var result = mvc.perform(get("/internal/openapi"));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/auth/csrf'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/csrf'].get.parameters").doesNotExist());
    }

    @Test
    void given_sameToken_when_concurrentUnsafeRequests_then_allSucceed() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        List<Callable<Integer>> requests = new ArrayList<>();

        for (int i = 0; i < 8; i++) {
            // Independent resources, so only CSRF (not optimistic locking) could reject them.
            MockHttpServletRequestBuilder request =
                    owner.post("/api/v1/workspaces").content("{\"name\":\"Workspace " + i + "\"}");
            requests.add(() -> mvc.perform(request).andReturn().getResponse().getStatus());
        }

        // WHEN
        List<Integer> statuses = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(4)) {
            for (Future<Integer> status : executor.invokeAll(requests)) {
                statuses.add(status.get());
            }
        }

        // THEN
        assertThat(statuses).containsOnly(201);
    }

    @Test
    void given_existingToken_when_loggingIn_then_tokenRotated() throws Exception {
        // GIVEN
        api.setup("owner@example.com");

        // WHEN
        MockHttpServletResponse response =
                mvc.perform(
                                post("/api/v1/auth/login")
                                        .with(csrf())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                Json.write(
                                                        Map.of(
                                                                "email",
                                                                "owner@example.com",
                                                                "password",
                                                                Api.PASSWORD))))
                        .andReturn()
                        .getResponse();

        // THEN
        assertThat(response.getStatus()).isEqualTo(200);
        assertRotated(response);
    }

    @Test
    void given_signedInSession_when_loggingOut_then_tokenRotated() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        MockHttpServletResponse response =
                mvc.perform(owner.post("/api/v1/auth/logout")).andReturn().getResponse();

        // THEN
        assertThat(response.getStatus()).isEqualTo(204);
        assertRotated(response);
    }

    @Test
    void given_rotatedToken_when_oldTokenUsedAfterLogin_then_newTokenAccepted() throws Exception {
        // GIVEN
        api.setup("owner@example.com");
        MockHttpServletResponse login =
                mvc.perform(
                                post("/api/v1/auth/login")
                                        .with(csrf())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                Json.write(
                                                        Map.of(
                                                                "email",
                                                                "owner@example.com",
                                                                "password",
                                                                Api.PASSWORD))))
                        .andReturn()
                        .getResponse();
        String token = login.getCookie(COOKIE).getValue();

        // WHEN
        var result =
                mvc.perform(
                        post("/api/v1/auth/logout")
                                .cookie(login.getCookie("LO_SESSION"), new Cookie(COOKIE, token))
                                .header("X-XSRF-TOKEN", token));

        // THEN
        result.andExpect(status().isNoContent());
    }

    private static void assertRotated(MockHttpServletResponse response) {
        List<String> values = xsrfCookies(response);

        assertThat(values).hasSize(1);
        assertThat(values.getFirst()).isNotBlank().isNotEqualTo(Csrf.TOKEN);
    }

    private static List<String> xsrfCookies(MockHttpServletResponse response) {
        List<String> values = new ArrayList<>();

        for (Cookie cookie : response.getCookies()) {
            if (COOKIE.equals(cookie.getName())) {
                values.add(cookie.getValue());
            }
        }

        return values;
    }
}
