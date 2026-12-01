// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.apikeys;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

class ApiKeyIntegrationTest extends IntegrationTest {

    @Test
    void given_owner_when_createKey_then_secretIsReturnedOnceAndListedWithoutSecret()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        var created =
                mvc.perform(
                        owner.post("/api/v1/api-keys")
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "name",
                                                        "CI",
                                                        "scopes",
                                                        List.of("audit:read")))));

        // THEN
        created.andExpect(status().isCreated())
                .andExpect(jsonPath("$.secret").value(startsWith("lo_")))
                .andExpect(jsonPath("$.apiKey.scopes[0]").value("audit:read"));
        mvc.perform(owner.get("/api/v1/api-keys"))
                .andExpect(jsonPath("$.items[0].name").value("CI"))
                .andExpect(jsonPath("$.items[0].secret").doesNotExist());
    }

    @Test
    void given_keyWithScope_when_calling_then_scopeIsEnforced() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String key = api.apiKey(owner, "workspace:read");

        // WHEN
        var allowed = mvc.perform(Api.keyGet(key, "/api/v1/workspaces/{id}", owner.workspaceId()));
        var denied = mvc.perform(Api.keyGet(key, "/api/v1/audit-events"));

        // THEN
        allowed.andExpect(status().isOk());
        denied.andExpect(status().isForbidden());
    }

    @Test
    void given_humanOnlyScope_when_createKey_then_rejected() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        var result =
                mvc.perform(
                        owner.post("/api/v1/api-keys")
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "name",
                                                        "x",
                                                        "scopes",
                                                        List.of("members:manage")))));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_GRANTABLE"));
    }

    @Test
    void given_unknownScope_when_createKey_then_rejected() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        var result =
                mvc.perform(
                        owner.post("/api/v1/api-keys")
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "name",
                                                        "x",
                                                        "scopes",
                                                        List.of("root:all")))));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].code").value("UNKNOWN"));
    }

    @Test
    void given_revokedKey_when_calling_then_unauthenticated() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String key = api.apiKey(owner, "audit:read");
        String keyId =
                (String)
                        ((Map<?, ?>)
                                        ((List<?>)
                                                        Json.readMap(
                                                                        mvc.perform(
                                                                                        owner.get(
                                                                                                "/api/v1/api-keys"))
                                                                                .andReturn()
                                                                                .getResponse()
                                                                                .getContentAsString())
                                                                .get("items"))
                                                .getFirst())
                                .get("id");

        // WHEN
        mvc.perform(owner.delete("/api/v1/api-keys/{id}", keyId)).andExpect(status().isNoContent());

        // THEN
        mvc.perform(Api.keyGet(key, "/api/v1/audit-events")).andExpect(status().isUnauthorized());
    }

    @Test
    void given_keyOfDeletedWorkspace_when_calling_then_unauthenticated() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String key = api.apiKey(owner, "audit:read");
        mvc.perform(owner.delete("/api/v1/workspaces/{id}", owner.workspaceId()))
                .andExpect(status().isNoContent());

        // WHEN
        var result = mvc.perform(Api.keyGet(key, "/api/v1/audit-events"));

        // THEN
        result.andExpect(status().isUnauthorized());
    }

    @Test
    void given_invalidKey_when_calling_then_unauthenticated() throws Exception {
        // WHEN
        var result =
                mvc.perform(
                        get("/api/v1/audit-events")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer lo_not-a-real-key"));

        // THEN
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    }

    @Test
    void given_apiKey_when_managingKeys_then_forbiddenBecauseOnlyPeopleManageKeys()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String key = api.apiKey(owner, "audit:read");

        // WHEN
        var result = mvc.perform(Api.keyGet(key, "/api/v1/api-keys"));

        // THEN
        result.andExpect(status().isForbidden());
    }

    @Test
    void given_admin_when_createKeyWithScopeTheyHold_then_created() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Api.Session admin = people.join(owner, "admin@example.com", "ADMIN");

        // WHEN
        var result =
                mvc.perform(
                        admin.post("/api/v1/api-keys")
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "name",
                                                        "x",
                                                        "scopes",
                                                        List.of("contacts:write")))));

        // THEN
        result.andExpect(status().isCreated());
    }
}
