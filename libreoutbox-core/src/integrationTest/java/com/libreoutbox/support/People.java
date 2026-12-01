// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.support;

import static com.libreoutbox.support.Csrf.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.libreoutbox.common.json.Json;
import java.net.URI;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.test.web.servlet.MockMvc;

/** Adds members to workspaces through the public invitation flow. */
@Component
@RequiredArgsConstructor
public class People {
    private final MockMvc mvc;
    private final Api api;

    /** Invites {@code email} with {@code role} and registers the account; returns its session. */
    public Api.Session join(Api.Session inviter, String email, String role) throws Exception {
        String response =
                mvc.perform(
                                inviter.post(
                                                "/api/v1/workspaces/{id}/invitations",
                                                inviter.workspaceId())
                                        .content(Json.write(Map.of("email", email, "role", role))))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String acceptUrl = (String) Json.readMap(response).get("acceptUrl");
        String token = URI.create(acceptUrl).getQuery().substring("token=".length());

        mvc.perform(
                post("/api/v1/invitations/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                Json.write(
                                        Map.of(
                                                "token",
                                                token,
                                                "password",
                                                Api.PASSWORD,
                                                "displayName",
                                                role))));

        return api.login(email, Api.PASSWORD).inWorkspace(inviter.workspaceId());
    }
}
