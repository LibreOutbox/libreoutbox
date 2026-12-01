// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.IntegrationTest;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

class ProviderIntegrationTest extends IntegrationTest {
    private static final String PASSWORD = "smtp-secret-password";

    @RegisterExtension
    static final GreenMailExtension SMTP =
            new GreenMailExtension(ServerSetupTest.SMTP.dynamicPort())
                    .withConfiguration(
                            GreenMailConfiguration.aConfig().withUser("mailer", PASSWORD));

    @Autowired private JdbcTemplate jdbc;

    @Test
    void given_owner_when_createSmtpProvider_then_firstIsDefaultAndPasswordIsNeverReturned()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions result =
                mvc.perform(owner.post("/api/v1/providers").content(Json.write(smtp("Main"))));

        // THEN
        String body =
                result.andExpect(status().isCreated())
                        .andExpect(jsonPath("$.default").value(true))
                        .andExpect(jsonPath("$.status").value("ACTIVE"))
                        .andExpect(jsonPath("$.smtp.host").value("localhost"))
                        .andExpect(jsonPath("$.smtp.passwordConfigured").value(true))
                        .andExpect(jsonPath("$.smtp.password").doesNotExist())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(body).doesNotContain(PASSWORD);
        String stored =
                jdbc.queryForObject(
                        "select secret_ciphertext from libreoutbox.providers", String.class);
        assertThat(stored).isNotBlank().doesNotContain(PASSWORD);
        mvc.perform(owner.get("/api/v1/providers"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].smtp.password").doesNotExist());
    }

    @Test
    void given_existingDefault_when_createSecondAndMakeItDefault_then_exactlyOneDefault()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String first = create(owner, smtp("First"));
        String second = create(owner, smtp("Second"));

        // WHEN
        ResultActions result = mvc.perform(owner.post("/api/v1/providers/{id}/default", second));

        // THEN
        result.andExpect(status().isOk()).andExpect(jsonPath("$.default").value(true));
        mvc.perform(owner.get("/api/v1/providers/{id}", first))
                .andExpect(jsonPath("$.default").value(false));
        Integer defaults =
                jdbc.queryForObject(
                        "select count(*) from libreoutbox.providers where is_default = true",
                        Integer.class);
        assertThat(defaults).isEqualTo(1);
    }

    @Test
    void given_defaultProvider_when_delete_then_oldestRemainingIsPromoted() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String first = create(owner, smtp("First"));
        String second = create(owner, smtp("Second"));
        create(owner, smtp("Third"));

        // WHEN
        ResultActions result = mvc.perform(owner.delete("/api/v1/providers/{id}", first));

        // THEN
        result.andExpect(status().isNoContent());
        mvc.perform(owner.get("/api/v1/providers/{id}", second))
                .andExpect(jsonPath("$.default").value(true));
        mvc.perform(owner.get("/api/v1/providers/{id}", first)).andExpect(status().isNotFound());
    }

    @Test
    void given_storedPassword_when_patchWithoutPassword_then_passwordIsKept() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, smtp("Main"));

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.patch("/api/v1/providers/{id}", id)
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "name",
                                                        "Renamed",
                                                        "smtp",
                                                        Map.of("port", 2525)))));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renamed"))
                .andExpect(jsonPath("$.smtp.port").value(2525))
                .andExpect(jsonPath("$.smtp.host").value("localhost"))
                .andExpect(jsonPath("$.smtp.passwordConfigured").value(true));
    }

    @Test
    void given_storedPassword_when_patchWithEmptyPassword_then_passwordIsCleared()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, smtp("Main"));

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.patch("/api/v1/providers/{id}", id)
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "replyTo",
                                                        "",
                                                        "smtp",
                                                        Map.of("password", "", "username", "")))));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.replyTo").value(nullValue()))
                .andExpect(jsonPath("$.smtp.username").value(nullValue()))
                .andExpect(jsonPath("$.smtp.passwordConfigured").value(false));
    }

    @Test
    void given_validCredentials_when_testProvider_then_emailIsSentAndSuccessRecorded()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, smtp("Main"));

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/providers/{id}/test", id)
                                .content(Json.write(Map.of("to", "me@example.com"))));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.errorCode").value(nullValue()));
        assertThat(SMTP.getReceivedMessages()).hasSize(1);
        assertThat(SMTP.getReceivedMessages()[0].getAllRecipients()[0].toString())
                .isEqualTo("me@example.com");
        mvc.perform(owner.get("/api/v1/providers/{id}", id))
                .andExpect(jsonPath("$.lastTestSucceeded").value(true))
                .andExpect(jsonPath("$.lastTestedAt").isNotEmpty());
    }

    @Test
    void given_wrongPassword_when_testProvider_then_safeFailureIsRecorded() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> request = smtp("Main");
        request.put("smtp", smtpSettings("wrong-password-value"));
        String id = create(owner, request);

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/providers/{id}/test", id)
                                .content(Json.write(Map.of("to", "me@example.com"))));

        // THEN
        String body =
                result.andExpect(status().isOk())
                        .andExpect(jsonPath("$.success").value(false))
                        .andExpect(jsonPath("$.errorCode").value("SMTP_AUTHENTICATION_FAILED"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        // The SMTP reply code must not leak; the timestamp is left out, its digits may contain it.
        assertThat(body.replaceAll("\"testedAt\":\"[^\"]*\"", ""))
                .doesNotContain("wrong-password-value", "535");
        mvc.perform(owner.get("/api/v1/providers/{id}", id))
                .andExpect(jsonPath("$.lastTestSucceeded").value(false));
    }

    @Test
    void given_consoleAllowedByServer_when_createAndTestConsoleProvider_then_succeeds()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id =
                create(
                        owner,
                        Map.of("name", "Dev", "type", "CONSOLE", "fromEmail", "dev@example.com"));

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/providers/{id}/test", id)
                                .content(Json.write(Map.of("to", "me@example.com"))));

        // THEN
        result.andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        mvc.perform(owner.get("/api/v1/providers/{id}", id))
                .andExpect(jsonPath("$.smtp").doesNotExist());
    }

    @Test
    void given_invalidRequest_when_create_then_fieldErrorsWithStableCodes() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> request = smtp("x".repeat(101));
        request.put("fromEmail", "not-an-email");
        request.put("smtp", Map.of("host", "localhost", "port", 0, "security", "NONE"));

        // WHEN
        ResultActions result =
                mvc.perform(owner.post("/api/v1/providers").content(Json.write(request)));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fields[0].field").value("fromEmail"))
                .andExpect(jsonPath("$.error.fields[0].code").value("EMAIL"))
                .andExpect(jsonPath("$.error.fields[1].field").value("name"))
                .andExpect(jsonPath("$.error.fields[1].code").value("LENGTH"))
                .andExpect(jsonPath("$.error.fields[2].field").value("smtp.port"))
                .andExpect(jsonPath("$.error.fields[2].code").value("RANGE"));
    }

    @Test
    void given_fromNameWithLineBreak_when_create_then_rejected() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> request = smtp("Main");
        request.put("fromName", "Evil\r\nBcc: victim@example.com");

        // WHEN
        ResultActions result =
                mvc.perform(owner.post("/api/v1/providers").content(Json.write(request)));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("fromName"));
    }

    @Test
    void given_smtpTypeWithoutSettings_when_create_then_smtpRequired() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/providers")
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "name",
                                                        "x",
                                                        "type",
                                                        "SMTP",
                                                        "fromEmail",
                                                        "a@example.com"))));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("smtp"))
                .andExpect(jsonPath("$.error.fields[0].code").value("REQUIRED"));
    }

    @Test
    void given_viewer_when_readingAndManaging_then_readAllowedAndManageForbidden()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, smtp("Main"));
        Api.Session viewer = people.join(owner, "viewer@example.com", "VIEWER");

        // WHEN
        ResultActions read = mvc.perform(viewer.get("/api/v1/providers/{id}", id));
        ResultActions write =
                mvc.perform(viewer.post("/api/v1/providers").content(Json.write(smtp("x"))));
        ResultActions test =
                mvc.perform(
                        viewer.post("/api/v1/providers/{id}/test", id)
                                .content(Json.write(Map.of("to", "me@example.com"))));

        // THEN
        read.andExpect(status().isOk());
        write.andExpect(status().isForbidden());
        test.andExpect(status().isForbidden());
        assertThat(SMTP.getReceivedMessages()).isEmpty();
    }

    @Test
    void given_readOnlyApiKey_when_deleting_then_forbidden() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, smtp("Main"));
        String key = api.apiKey(owner, "providers:read");

        // WHEN
        ResultActions list = mvc.perform(Api.keyGet(key, "/api/v1/providers"));
        ResultActions delete =
                mvc.perform(
                        Api.withKey(
                                MockMvcRequestBuilders.delete("/api/v1/providers/{id}", id), key));

        // THEN
        list.andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(id));
        delete.andExpect(status().isForbidden());
    }

    @Test
    void given_providerInAnotherWorkspace_when_accessing_then_notFound() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, smtp("Main"));
        Api.Session other = owner.inWorkspace(secondWorkspace(owner));

        // WHEN
        ResultActions get = mvc.perform(other.get("/api/v1/providers/{id}", id));
        ResultActions patch =
                mvc.perform(
                        other.patch("/api/v1/providers/{id}", id)
                                .content(Json.write(Map.of("name", "x"))));
        ResultActions makeDefault = mvc.perform(other.post("/api/v1/providers/{id}/default", id));
        ResultActions test =
                mvc.perform(
                        other.post("/api/v1/providers/{id}/test", id)
                                .content(Json.write(Map.of("to", "me@example.com"))));
        ResultActions delete = mvc.perform(other.delete("/api/v1/providers/{id}", id));

        // THEN
        get.andExpect(status().isNotFound());
        patch.andExpect(status().isNotFound());
        makeDefault.andExpect(status().isNotFound());
        test.andExpect(status().isNotFound());
        delete.andExpect(status().isNotFound());
        mvc.perform(other.get("/api/v1/providers"))
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void given_disabledProvider_when_patchStatus_then_statusIsReturned() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, smtp("Main"));

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.patch("/api/v1/providers/{id}", id)
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "status",
                                                        "DISABLED",
                                                        "fromName",
                                                        "New name"))));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISABLED"))
                .andExpect(jsonPath("$.fromName").value("New name"));
    }

    private UUID secondWorkspace(Api.Session owner) throws Exception {
        String body =
                mvc.perform(
                                owner.post("/api/v1/workspaces")
                                        .content(Json.write(Map.of("name", "Other"))))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        return UUID.fromString((String) Json.readMap(body).get("id"));
    }

    private String create(Api.Session owner, Map<String, Object> request) throws Exception {
        String body =
                mvc.perform(owner.post("/api/v1/providers").content(Json.write(request)))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        return (String) Json.readMap(body).get("id");
    }

    private static Map<String, Object> smtp(String name) {
        Map<String, Object> request = new HashMap<>();
        request.put("name", name);
        request.put("type", "SMTP");
        request.put("fromEmail", "hello@example.com");
        request.put("fromName", "Example");
        request.put("replyTo", "support@example.com");
        request.put("smtp", smtpSettings(PASSWORD));

        return request;
    }

    private static Map<String, Object> smtpSettings(String password) {
        return Map.of(
                "host",
                "localhost",
                "port",
                SMTP.getSmtp().getPort(),
                "security",
                "NONE",
                "username",
                "mailer",
                "password",
                password);
    }
}
