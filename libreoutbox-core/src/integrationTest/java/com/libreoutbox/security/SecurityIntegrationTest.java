// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.security;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.support.Api;
import com.libreoutbox.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;

class SecurityIntegrationTest extends IntegrationTest {

    @Test
    void given_sessionWithoutCsrfToken_when_mutating_then_forbidden() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        var result =
                mvc.perform(
                        post("/api/v1/workspaces")
                                .cookie(owner.cookie())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"x\"}"));

        // THEN
        result.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("CSRF_TOKEN_INVALID"));
    }

    @Test
    void given_noCredentials_when_mutating_then_unauthorizedInSharedShape() throws Exception {
        // WHEN
        var result =
                mvc.perform(
                        post("/api/v1/contacts")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"email\":\"ada@example.com\"}"));

        // THEN
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.path").value("/api/v1/contacts"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void given_apiKeyWithoutCsrfToken_when_mutating_then_accepted() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String key = api.apiKey(owner, "contacts:write");

        // WHEN
        var result =
                mvc.perform(
                        Api.withKey(
                                post("/api/v1/contacts")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"email\":\"ada@example.com\"}"),
                                key));

        // THEN
        result.andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/auth/login", "/api/v1/auth/signup", "/api/v1/setup"})
    void given_noCredentials_when_signingInWithoutCsrfToken_then_forbidden(String path)
            throws Exception {
        // WHEN
        var result =
                mvc.perform(
                        post(path)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"email\":\"ada@example.com\"}"));

        // THEN
        result.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("CSRF_TOKEN_INVALID"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/health", "/v1/setup/status", "/v3/api-docs", "/t/o/x"})
    void given_pathOutsideApiAndInternal_when_requested_then_denied(String path) throws Exception {
        // WHEN
        var result = mvc.perform(get(path));

        // THEN
        result.andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/internal/health",
                "/internal/health/liveness",
                "/internal/health/readiness"
            })
    void given_healthEndpoint_when_requested_then_availableUnderInternal(String path)
            throws Exception {
        // WHEN
        var result = mvc.perform(get(path));

        // THEN
        result.andExpect(status().isOk());
    }

    @Test
    void given_openApiDocument_when_requested_then_servedUnderInternalWithApiPaths()
            throws Exception {
        // WHEN
        var result = mvc.perform(get("/internal/openapi"));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/setup/status']").exists())
                .andExpect(jsonPath("$.paths['/api/u/{token}']").exists())
                .andExpect(
                        jsonPath(
                                        "$.paths['/api/v1/contacts'].get.responses['401'].content"
                                                + "['application/json'].schema['$ref']")
                                .value("#/components/schemas/ErrorResponse"))
                .andExpect(jsonPath("$.paths['/api/v1/contacts'].get.responses['500']").exists())
                .andExpect(
                        jsonPath("$.paths['/api/v1/setup/status'].get.responses['401']")
                                .doesNotExist())
                .andExpect(jsonPath("$.components.schemas.ErrorDetail").exists());
    }

    @Test
    void given_anyResponse_when_requested_then_securityHeadersAreSet() throws Exception {
        // WHEN
        var result = mvc.perform(get("/api/v1/setup/status"));

        // THEN
        result.andExpect(header().exists("Content-Security-Policy"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"));
    }

    @Test
    void given_oversizedBody_when_posting_then_payloadTooLarge() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String body = "{\"name\":\"" + "x".repeat(1_100_000) + "\"}";

        // WHEN
        var result = mvc.perform(owner.post("/api/v1/workspaces").content(body));

        // THEN
        result.andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.error.code").value("PAYLOAD_TOO_LARGE"));
    }

    @Test
    void given_malformedWorkspaceHeader_when_requesting_then_forbidden() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        var result =
                mvc.perform(
                        get("/api/v1/audit-events")
                                .cookie(owner.cookie())
                                .header("X-Workspace-Id", "not-a-uuid"));

        // THEN
        result.andExpect(status().isForbidden());
    }

    @Test
    void given_sessionWithoutWorkspace_when_workspaceEndpoint_then_workspaceRequired()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        var result = mvc.perform(get("/api/v1/audit-events").cookie(owner.cookie()));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("WORKSPACE_REQUIRED"));
    }

    @Test
    void given_malformedJson_when_posting_then_badRequestInSharedShape() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        var result = mvc.perform(owner.post("/api/v1/workspaces").content("{not json"));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.error.message").value("The request is malformed."))
                .andExpect(
                        jsonPath("$.error.details")
                                .value("The request body is missing or is not valid JSON."))
                .andExpect(jsonPath("$.path").value("/api/v1/workspaces"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void given_wrongMethod_when_requesting_then_methodNotAllowedWithAllowHeader() throws Exception {
        // WHEN
        var result = mvc.perform(get("/api/v1/auth/login"));

        // THEN
        result.andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", containsString("POST")));
    }

    @Test
    void given_unknownApiPath_when_requestedWithSession_then_notFound() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        var result = mvc.perform(owner.get("/api/v1/does-not-exist"));

        // THEN
        result.andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @CsvSource({"404,NOT_FOUND", "405,METHOD_NOT_ALLOWED", "401,UNAUTHENTICATED"})
    void given_statusOnlyServletError_when_errorPageRendered_then_sharedShape(
            int status, String code) throws Exception {
        // WHEN
        var result =
                mvc.perform(
                        get("/error")
                                .requestAttr("jakarta.servlet.error.status_code", status)
                                .requestAttr("jakarta.servlet.error.request_uri", "/api/v1/x"));

        // THEN
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.error.code").value(code))
                .andExpect(jsonPath("$.path").value("/api/v1/x"));
    }

    @Test
    void given_wrongContentType_when_posting_then_unsupportedMediaType() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        var result =
                mvc.perform(
                        owner.post("/api/v1/workspaces")
                                .contentType(MediaType.TEXT_PLAIN)
                                .content("name"));

        // THEN
        result.andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.error.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void given_unauthenticatedRequest_when_apiEndpoint_then_errorInSharedShape() throws Exception {
        // WHEN
        var result = mvc.perform(get("/api/v1/contacts"));

        // THEN
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.path").value("/api/v1/contacts"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void given_servletError_when_errorPageRendered_then_sharedShapeWithoutInternals()
            throws Exception {
        // WHEN
        var result =
                mvc.perform(
                        get("/error")
                                .requestAttr("jakarta.servlet.error.status_code", 500)
                                .requestAttr("jakarta.servlet.error.request_uri", "/api/v1/x")
                                .requestAttr(
                                        "jakarta.servlet.error.exception",
                                        new IllegalStateException("secret detail")));

        // THEN
        result.andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.path").value("/api/v1/x"))
                .andExpect(content().string(not(containsString("secret detail"))));
    }
}
