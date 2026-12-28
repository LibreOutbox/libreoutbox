// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.system;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.support.Api;
import com.libreoutbox.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SystemVersionsIntegrationTest extends IntegrationTest {
    private static final String PATH = "/api/v1/system/versions";

    @Test
    void given_owner_when_gettingVersions_then_everyComponentIsListed() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        // THEN
        mvc.perform(owner.get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.updateCheckEnabled").value(false))
                .andExpect(jsonPath("$.updatesCheckedAt").doesNotExist())
                .andExpect(
                        jsonPath("$.components[*].component")
                                .value(contains("SERVER", "DASHBOARD", "RENDERER")));
    }

    @ParameterizedTest
    @CsvSource({"ADMIN,200", "EDITOR,403", "VIEWER,403"})
    void given_member_when_gettingVersions_then_onlyAdminsMay(String role, int expected)
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Api.Session member = people.join(owner, "member@example.com", role);

        // WHEN
        // THEN
        mvc.perform(member.get(PATH)).andExpect(status().is(expected));
    }

    @Test
    void given_apiKeyOrNoCredentials_when_gettingVersions_then_refused() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String key = api.apiKey(owner, "workspace:read", "audit:read");

        // WHEN
        // THEN
        mvc.perform(Api.keyGet(key, PATH)).andExpect(status().isForbidden());
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
    }
}
