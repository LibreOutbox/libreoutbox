// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity;

import static com.libreoutbox.support.Csrf.csrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.identity.entity.Installation;
import com.libreoutbox.identity.repository.InstallationRepository;
import com.libreoutbox.identity.service.SetupCodeService;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.IntegrationTest;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

@TestPropertySource(properties = "libreoutbox.identity.setup-code=")
class GeneratedSetupCodeIntegrationTest extends IntegrationTest {
    private static final String FORMAT = "[0-9A-HJKMNP-TV-Z]{4}(-[0-9A-HJKMNP-TV-Z]{4}){2}";

    @Autowired private SetupCodeService codes;
    @Autowired private InstallationRepository installations;

    @Test
    void given_noConfiguredCode_when_starting_then_codeIsGeneratedAndOnlyItsHashIsStored() {
        // WHEN
        Optional<String> code = codes.initialize();

        // THEN
        assertThat(code).hasValueSatisfying(value -> assertThat(value).matches(FORMAT));
        assertThat(storedHash()).hasSize(64).isNotEqualTo(code.get());
    }

    @Test
    void given_restart_when_settingUp_then_onlyTheNewestCodeWorks() throws Exception {
        // GIVEN
        String first = codes.initialize().orElseThrow();
        String second = codes.initialize().orElseThrow();

        // WHEN
        ResultActions old = setup(first);
        ResultActions current = setup(second);

        // THEN
        old.andExpect(status().isBadRequest());
        current.andExpect(status().isCreated());
        assertThat(storedHash()).isNull();
    }

    @Test
    void given_completedSetup_when_starting_then_noCodeIsGenerated() throws Exception {
        // GIVEN
        setup(codes.initialize().orElseThrow()).andExpect(status().isCreated());

        // WHEN
        Optional<String> code = codes.initialize();

        // THEN
        assertThat(code).isEmpty();
        assertThat(storedHash()).isNull();
    }

    private String storedHash() {
        return installations
                .findById(Installation.SINGLETON_ID)
                .map(Installation::getSetupCodeHash)
                .orElse(null);
    }

    private ResultActions setup(String code) throws Exception {
        return mvc.perform(
                post("/api/v1/setup")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                Json.write(
                                        Map.of(
                                                "email", "owner@example.com",
                                                "password", Api.PASSWORD,
                                                "displayName", "Owner",
                                                "workspaceName", "Acme",
                                                "setupCode", code))));
    }
}
