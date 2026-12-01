// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.IntegrationTest;
import com.libreoutbox.webhooks.model.WebhookResult;
import com.libreoutbox.webhooks.service.WebhookDispatcher;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

class WebhookEndpointIntegrationTest extends IntegrationTest {
    private static final String SECRET = "whsec-integration-secret-value-of-32+chars";

    @RegisterExtension
    static final WireMockExtension SERVER =
            WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @Autowired private WebhookDispatcher dispatcher;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void given_owner_when_createEndpoint_then_secretIsWriteOnlyAndEncrypted() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/webhook-endpoints")
                                .content(Json.write(endpoint("crm"))));

        // THEN
        String body =
                result.andExpect(status().isCreated())
                        .andExpect(jsonPath("$.key").value("crm"))
                        .andExpect(jsonPath("$.signingSecretConfigured").value(true))
                        .andExpect(jsonPath("$.signingSecret").doesNotExist())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(body).doesNotContain(SECRET);
        assertThat(
                        jdbc.queryForObject(
                                "select secret_ciphertext from libreoutbox.webhook_endpoints",
                                String.class))
                .doesNotContain(SECRET);
    }

    @Test
    void given_storedEndpoint_when_dispatcherDelivers_then_requestIsSignedWithStoredSecret()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        mvc.perform(owner.post("/api/v1/webhook-endpoints").content(Json.write(endpoint("crm"))))
                .andExpect(status().isCreated());
        SERVER.stubFor(post("/hook").willReturn(aResponse().withStatus(200)));

        // WHEN
        WebhookResult result =
                dispatcher.deliver(owner.workspaceId(), "crm", "POST", Map.of("a", 1));

        // THEN
        assertThat(result.succeeded()).isTrue();
        SERVER.verify(
                postRequestedFor(urlEqualTo("/hook"))
                        .withHeader("X-LibreOutbox-Signature", matching("t=\\d+,v1=[0-9a-f]{64}")));
    }

    @Test
    void given_endpointInAnotherWorkspace_when_dispatching_then_notFound() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        mvc.perform(owner.post("/api/v1/webhook-endpoints").content(Json.write(endpoint("crm"))))
                .andExpect(status().isCreated());

        // WHEN
        WebhookResult result = dispatcher.deliver(secondWorkspace(owner), "crm", "POST", Map.of());

        // THEN
        assertThat(result.errorCode()).isEqualTo("WEBHOOK_ENDPOINT_NOT_FOUND");
    }

    @Test
    void given_duplicateKey_when_create_then_conflict() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        mvc.perform(owner.post("/api/v1/webhook-endpoints").content(Json.write(endpoint("crm"))))
                .andExpect(status().isCreated());

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/webhook-endpoints")
                                .content(Json.write(endpoint("crm"))));

        // THEN
        result.andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.fields[0].code").value("DUPLICATE"));
    }

    @Test
    void given_invalidRequest_when_create_then_fieldErrors() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> request = endpoint("Not A Key");
        request.put("signingSecret", "short");

        // WHEN
        ResultActions result =
                mvc.perform(owner.post("/api/v1/webhook-endpoints").content(Json.write(request)));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("key"))
                .andExpect(jsonPath("$.error.fields[1].field").value("signingSecret"))
                .andExpect(jsonPath("$.error.fields[1].code").value("LENGTH"));
    }

    @ParameterizedTest
    @CsvSource({"31, 400", "32, 201", "256, 201", "257, 400"})
    void given_signingSecretLength_when_create_then_only32To256CharactersAreAccepted(
            int length, int expectedStatus) throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> request = endpoint("crm");
        request.put("signingSecret", "s".repeat(length));

        // WHEN
        ResultActions result =
                mvc.perform(owner.post("/api/v1/webhook-endpoints").content(Json.write(request)));

        // THEN
        result.andExpect(status().is(expectedStatus));
    }

    @Test
    void given_urlWithCredentials_when_create_then_rejected() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> request = endpoint("crm");
        request.put("url", "https://user:pw@example.com/hook");

        // WHEN
        ResultActions result =
                mvc.perform(owner.post("/api/v1/webhook-endpoints").content(Json.write(request)));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fields[0].field").value("url"));
    }

    @Test
    void given_endpoint_when_patchWithEmptySecretAndNewKey_then_secretRemovedAndKeyChanged()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, endpoint("crm"));

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.patch("/api/v1/webhook-endpoints/{id}", id)
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "signingSecret",
                                                        "",
                                                        "key",
                                                        "crm-v2",
                                                        "name",
                                                        "CRM v2"))));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.key").value("crm-v2"))
                .andExpect(jsonPath("$.name").value("CRM v2"))
                .andExpect(jsonPath("$.signingSecretConfigured").value(false));
    }

    @Test
    void given_endpoint_when_patchWithoutSecret_then_secretKept() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, endpoint("crm"));

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.patch("/api/v1/webhook-endpoints/{id}", id)
                                .content(Json.write(Map.of("url", SERVER.baseUrl() + "/other"))));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value(SERVER.baseUrl() + "/other"))
                .andExpect(jsonPath("$.signingSecretConfigured").value(true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"VIEWER", "EDITOR"})
    void given_roleWithoutWebhookPermissions_when_readingAndManaging_then_forbidden(String role)
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, endpoint("crm"));
        Api.Session member = people.join(owner, "member@example.com", role);

        // WHEN
        ResultActions read = mvc.perform(member.get("/api/v1/webhook-endpoints/{id}", id));
        ResultActions list = mvc.perform(member.get("/api/v1/webhook-endpoints"));
        ResultActions write = mvc.perform(member.delete("/api/v1/webhook-endpoints/{id}", id));

        // THEN
        read.andExpect(status().isForbidden());
        list.andExpect(status().isForbidden());
        write.andExpect(status().isForbidden());
    }

    @Test
    void given_admin_when_reading_then_allowed() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, endpoint("crm"));
        Api.Session admin = people.join(owner, "admin@example.com", "ADMIN");

        // WHEN
        ResultActions read = mvc.perform(admin.get("/api/v1/webhook-endpoints/{id}", id));
        ResultActions list = mvc.perform(admin.get("/api/v1/webhook-endpoints"));

        // THEN
        read.andExpect(status().isOk());
        list.andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void given_apiKeyWithSequencesReadOnly_when_listing_then_forbidden() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String key = api.apiKey(owner, "sequences:read");

        // WHEN
        ResultActions result = mvc.perform(Api.keyGet(key, "/api/v1/webhook-endpoints"));

        // THEN
        result.andExpect(status().isForbidden());
    }

    @Test
    void given_editor_when_creatingEndpoint_then_forbidden() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Api.Session editor = people.join(owner, "editor@example.com", "EDITOR");

        // WHEN
        ResultActions result =
                mvc.perform(
                        editor.post("/api/v1/webhook-endpoints")
                                .content(Json.write(endpoint("crm"))));

        // THEN
        result.andExpect(status().isForbidden());
    }

    @Test
    void given_endpointInAnotherWorkspace_when_accessing_then_notFound() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, endpoint("crm"));
        Api.Session other = owner.inWorkspace(secondWorkspace(owner));

        // WHEN
        ResultActions get = mvc.perform(other.get("/api/v1/webhook-endpoints/{id}", id));
        ResultActions patch =
                mvc.perform(
                        other.patch("/api/v1/webhook-endpoints/{id}", id)
                                .content(Json.write(Map.of("name", "x"))));
        ResultActions delete = mvc.perform(other.delete("/api/v1/webhook-endpoints/{id}", id));

        // THEN
        get.andExpect(status().isNotFound());
        patch.andExpect(status().isNotFound());
        delete.andExpect(status().isNotFound());
        mvc.perform(owner.get("/api/v1/webhook-endpoints/{id}", id)).andExpect(status().isOk());
    }

    @Test
    void given_endpoint_when_delete_then_gone() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String id = create(owner, endpoint("crm"));

        // WHEN
        ResultActions result = mvc.perform(owner.delete("/api/v1/webhook-endpoints/{id}", id));

        // THEN
        result.andExpect(status().isNoContent());
        mvc.perform(owner.get("/api/v1/webhook-endpoints/{id}", id))
                .andExpect(status().isNotFound());
    }

    private String create(Api.Session owner, Map<String, Object> request) throws Exception {
        String body =
                mvc.perform(owner.post("/api/v1/webhook-endpoints").content(Json.write(request)))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        return (String) Json.readMap(body).get("id");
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

    private static Map<String, Object> endpoint(String key) {
        Map<String, Object> request = new HashMap<>();
        request.put("key", key);
        request.put("name", "CRM");
        request.put("url", SERVER.baseUrl() + "/hook");
        request.put("signingSecret", SECRET);

        return request;
    }
}
