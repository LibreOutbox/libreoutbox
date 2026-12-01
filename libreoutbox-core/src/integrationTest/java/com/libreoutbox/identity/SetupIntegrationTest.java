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
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class SetupIntegrationTest extends IntegrationTest {

    @Test
    void given_freshInstallation_when_status_then_setupIsRequired() throws Exception {
        // WHEN
        var result = mvc.perform(get("/api/v1/setup/status"));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.setupRequired").value(true))
                .andExpect(jsonPath("$.signupEnabled").value(false));
    }

    @Test
    void given_freshInstallation_when_setupWithCode_then_ownerAndWorkspaceAreCreatedAndSignedIn()
            throws Exception {
        // WHEN
        var result = setup(body("Owner@Example.com", "  test-SETUP-code-0001 "));

        // THEN
        result.andExpect(status().isCreated())
                .andExpect(cookie().httpOnly("LO_SESSION", true))
                .andExpect(cookie().path("LO_SESSION", "/api"))
                .andExpect(jsonPath("$.user.email").value("owner@example.com"))
                .andExpect(jsonPath("$.workspaces[0].name").value("Acme"))
                .andExpect(jsonPath("$.workspaces[0].role").value("OWNER"));
        mvc.perform(get("/api/v1/setup/status"))
                .andExpect(jsonPath("$.setupRequired").value(false));
    }

    @Test
    void given_wrongCode_when_setup_then_fieldErrorAndNothingIsCreated() throws Exception {
        // WHEN
        var result = setup(body("owner@example.com", "WRONG-CODE-0000"));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("setupCode"))
                .andExpect(jsonPath("$.error.fields[0].code").value("INCORRECT"));
        mvc.perform(get("/api/v1/setup/status")).andExpect(jsonPath("$.setupRequired").value(true));
    }

    @Test
    void given_missingCode_when_setup_then_required() throws Exception {
        // GIVEN
        Map<String, Object> body = body("owner@example.com", null);

        // WHEN
        var result = setup(body);

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("setupCode"))
                .andExpect(jsonPath("$.error.fields[0].code").value("REQUIRED"));
    }

    @Test
    void given_repeatedWrongCodes_when_setup_then_rateLimitedEvenWithTheRightCode()
            throws Exception {
        // GIVEN
        for (int attempt = 0; attempt < 5; attempt++) {
            setup(body("owner@example.com", "WRONG-CODE-000" + attempt));
        }

        // WHEN
        var result = setup(body("owner@example.com", Api.SETUP_CODE));

        // THEN
        result.andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("RATE_LIMITED"));
    }

    @Test
    void given_completedSetup_when_setupAgain_then_gone() throws Exception {
        // GIVEN
        api.setup("owner@example.com");

        // WHEN
        var result = setup(body("attacker@example.com", Api.SETUP_CODE));

        // THEN
        result.andExpect(status().isGone())
                .andExpect(jsonPath("$.error.code").value("SETUP_COMPLETED"));
    }

    @Test
    void given_shortPassword_when_setup_then_fieldErrorIsReturned() throws Exception {
        // GIVEN
        Map<String, Object> body = body("owner@example.com", Api.SETUP_CODE);
        body.put("password", "short");

        // WHEN
        var result = setup(body);

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fields[0].field").value("password"))
                .andExpect(jsonPath("$.error.fields[0].code").value("LENGTH"));
    }

    @Test
    void given_noCsrfToken_when_setup_then_forbidden() throws Exception {
        // WHEN
        var result =
                mvc.perform(
                        post("/api/v1/setup")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(Json.write(body("owner@example.com", Api.SETUP_CODE))));

        // THEN
        result.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("CSRF_TOKEN_INVALID"));
    }

    private ResultActions setup(Map<String, Object> body) throws Exception {
        return mvc.perform(
                post("/api/v1/setup")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(Json.write(body)));
    }

    private static Map<String, Object> body(String email, String setupCode) {
        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        body.put("password", Api.PASSWORD);
        body.put("displayName", "Owner");
        body.put("workspaceName", "Acme");

        if (setupCode != null) {
            body.put("setupCode", setupCode);
        }

        return body;
    }
}
