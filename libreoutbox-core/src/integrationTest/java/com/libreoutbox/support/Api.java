// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.support;

import static com.libreoutbox.support.Csrf.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.libreoutbox.common.json.Json;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Integration-test client: sets up installations, signs in and builds authenticated requests
 * (session cookie + CSRF token + workspace header, or an API key).
 */
@Component
@RequiredArgsConstructor
public class Api {
    public static final String PASSWORD = "correct-horse-battery";
    public static final String SETUP_CODE = "test-setup-code-0001";

    private final MockMvc mvc;

    /** Completes first-run setup and returns the owner's session in the first workspace. */
    public Session setup(String email) throws Exception {
        MockHttpServletResponse response =
                mvc.perform(
                                post("/api/v1/setup")
                                        .with(csrf())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                Json.write(
                                                        Map.of(
                                                                "email",
                                                                email,
                                                                "password",
                                                                PASSWORD,
                                                                "displayName",
                                                                "Owner",
                                                                "workspaceName",
                                                                "Acme",
                                                                "setupCode",
                                                                SETUP_CODE))))
                        .andReturn()
                        .getResponse();

        return session(response);
    }

    public Session login(String email, String password) throws Exception {
        MockHttpServletResponse response =
                mvc.perform(
                                post("/api/v1/auth/login")
                                        .with(csrf())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                Json.write(
                                                        Map.of(
                                                                "email",
                                                                email,
                                                                "password",
                                                                password))))
                        .andReturn()
                        .getResponse();

        return session(response);
    }

    /**
     * Creates an API key with the given scopes in the session's workspace and returns its secret.
     */
    public String apiKey(Session owner, String... scopes) throws Exception {
        MockHttpServletResponse response =
                mvc.perform(
                                owner.post("/api/v1/api-keys")
                                        .content(
                                                Json.write(
                                                        Map.of(
                                                                "name",
                                                                "test",
                                                                "scopes",
                                                                List.of(scopes)))))
                        .andReturn()
                        .getResponse();

        return (String) Json.readMap(response.getContentAsString()).get("secret");
    }

    @SuppressWarnings("unchecked")
    private static Session session(MockHttpServletResponse response) throws Exception {
        Cookie cookie = response.getCookie("LO_SESSION");

        if (cookie == null) {
            throw new IllegalStateException(
                    "No session cookie: "
                            + response.getStatus()
                            + " "
                            + response.getContentAsString());
        }

        Map<String, Object> me = Json.readMap(response.getContentAsString());
        List<Map<String, Object>> workspaces = (List<Map<String, Object>>) me.get("workspaces");
        UUID workspaceId =
                workspaces.isEmpty()
                        ? null
                        : UUID.fromString((String) workspaces.getFirst().get("id"));

        return new Session(cookie, workspaceId);
    }

    /** A signed-in browser session. Request builders add the cookie, CSRF token and workspace. */
    public record Session(Cookie cookie, UUID workspaceId) {
        public MockHttpServletRequestBuilder get(String path, Object... variables) {
            return withWorkspace(MockMvcRequestBuildersBridge.get(path, variables));
        }

        public MockHttpServletRequestBuilder post(String path, Object... variables) {
            return json(withWorkspace(MockMvcRequestBuildersBridge.post(path, variables)));
        }

        public MockHttpServletRequestBuilder patch(String path, Object... variables) {
            return json(withWorkspace(MockMvcRequestBuildersBridge.patch(path, variables)));
        }

        public MockHttpServletRequestBuilder put(String path, Object... variables) {
            return json(withWorkspace(MockMvcRequestBuildersBridge.put(path, variables)));
        }

        public MockHttpServletRequestBuilder delete(String path, Object... variables) {
            return withWorkspace(MockMvcRequestBuildersBridge.delete(path, variables)).with(csrf());
        }

        public Session inWorkspace(UUID workspace) {
            return new Session(cookie, workspace);
        }

        private MockHttpServletRequestBuilder withWorkspace(MockHttpServletRequestBuilder builder) {
            builder.cookie(cookie);

            if (workspaceId != null) {
                builder.header("X-Workspace-Id", workspaceId.toString());
            }

            return builder;
        }

        private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder) {
            return builder.with(csrf()).contentType(MediaType.APPLICATION_JSON);
        }
    }

    /** Requests authenticated with an API key (no cookie, no CSRF token needed). */
    public static MockHttpServletRequestBuilder withKey(
            MockHttpServletRequestBuilder builder, String key) {
        return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + key)
                .contentType(MediaType.APPLICATION_JSON);
    }

    public static MockHttpServletRequestBuilder keyGet(
            String key, String path, Object... variables) {
        return withKey(get(path, variables), key);
    }

    public static MockHttpServletRequestBuilder keyPost(
            String key, String path, Object... variables) {
        return withKey(post(path, variables), key);
    }
}
