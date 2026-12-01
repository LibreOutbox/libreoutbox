// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import com.libreoutbox.support.IntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Create and update responses carry the server-generated {@code createdAt} and {@code updatedAt}
 * exactly as stored, so clients never need to reload a resource they have just written.
 */
class ResponseTimestampsIntegrationTest extends IntegrationTest {
    private static final Map<String, Object> PRO =
            Map.of("path", "contact.attributes.plan", "op", "eq", "value", "pro");

    private static final Map<String, Object> SMTP =
            Map.of(
                    "name",
                    "Main",
                    "type",
                    "SMTP",
                    "fromEmail",
                    "hello@example.com",
                    "smtp",
                    Map.of(
                            "host",
                            "localhost",
                            "port",
                            2525,
                            "security",
                            "NONE",
                            "username",
                            "mailer",
                            "password",
                            "smtp-secret-password"));

    private static final String NEWS_HTML =
            "<p>News</p><a href=\"{{unsubscribeUrl}}\">Unsubscribe</a>";

    static Stream<Arguments> resources() {
        return Stream.of(
                Arguments.of(
                        "/api/v1/contacts",
                        Map.of("email", "ada@example.com"),
                        Map.of("attributes", Map.of("firstName", "Ada"))),
                Arguments.of(
                        "/api/v1/audiences",
                        Map.of("key", "pro", "name", "Pro", "definition", PRO),
                        Map.of("name", "Pro customers")),
                Arguments.of("/api/v1/providers", SMTP, Map.of("name", "Renamed")),
                Arguments.of(
                        "/api/v1/templates",
                        Map.of(
                                "key",
                                "receipt",
                                "name",
                                "Receipt",
                                "category",
                                "TRANSACTIONAL",
                                "subject",
                                "Your receipt",
                                "html",
                                "<p>Thanks</p>"),
                        Map.of("name", "Renamed")),
                Arguments.of(
                        "/api/v1/partials",
                        Map.of("key", "footer", "name", "Footer", "content", "<p>Bye</p>"),
                        Map.of("name", "Shared footer")),
                Arguments.of(
                        "/api/v1/webhook-endpoints",
                        Map.of(
                                "key",
                                "crm",
                                "name",
                                "CRM",
                                "url",
                                "http://localhost:9/hook",
                                "signingSecret",
                                "whsec-integration-secret-value-of-32+chars"),
                        Map.of("name", "Renamed")),
                Arguments.of(
                        "/api/v1/sequences",
                        Map.of(
                                "key",
                                "onboarding",
                                "name",
                                "Onboarding",
                                "definition",
                                Map.of(
                                        "trigger",
                                        Map.of("type", "EVENT", "event", "user.signed_up"),
                                        "start",
                                        "end",
                                        "reentry",
                                        "ONCE",
                                        "steps",
                                        Map.of("end", Map.of("type", "EXIT", "reason", "done")))),
                        Map.of("name", "Renamed")),
                Arguments.of(
                        "/api/v1/campaigns",
                        Map.of(
                                "name",
                                "November",
                                "templateId",
                                "{template}",
                                "audienceId",
                                "{audience}"),
                        Map.of("name", "December")));
    }

    @ParameterizedTest
    @MethodSource("resources")
    void given_newResource_when_create_then_responseHasStoredTimestamps(
            String path, Map<String, Object> create, Map<String, Object> ignored) throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        String body = fixture(owner, create);

        // WHEN
        Map<String, Object> created =
                Bodies.read(
                        mvc.perform(owner.post(path).content(body))
                                .andExpect(status().isCreated()));

        // THEN
        Map<String, Object> stored = get(owner, path, created);
        assertThat(created.get("createdAt")).isNotNull().isEqualTo(stored.get("createdAt"));
        assertThat(created.get("updatedAt")).isNotNull().isEqualTo(stored.get("updatedAt"));
    }

    @ParameterizedTest
    @MethodSource("resources")
    void given_existingResource_when_patch_then_responseHasNewStoredUpdatedAt(
            String path, Map<String, Object> create, Map<String, Object> patch) throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> created =
                Bodies.read(
                        mvc.perform(owner.post(path).content(fixture(owner, create)))
                                .andExpect(status().isCreated()));

        // WHEN
        Map<String, Object> updated =
                Bodies.read(
                        mvc.perform(
                                        owner.patch(path + "/{id}", created.get("id"))
                                                .content(Json.write(patch)))
                                .andExpect(status().isOk()));

        // THEN
        Map<String, Object> stored = get(owner, path, created);
        assertThat(updated.get("updatedAt")).isNotNull().isEqualTo(stored.get("updatedAt"));
        assertThat(updated.get("createdAt")).isEqualTo(created.get("createdAt"));
        assertThat(instant(updated, "updatedAt")).isAfter(instant(created, "updatedAt"));
    }

    static Stream<Arguments> createOnlyResources() {
        return Stream.of(
                Arguments.of(
                        "/api/v1/suppressions",
                        Map.of("email", "ada@example.com", "reason", "HARD_BOUNCE"),
                        "$"),
                Arguments.of("/api/v1/workspaces", Map.of("name", "Second"), "$"),
                Arguments.of(
                        "/api/v1/api-keys",
                        Map.of("name", "CI", "scopes", List.of("contacts:read")),
                        "$.apiKey"),
                Arguments.of(
                        "/api/v1/workspaces/{workspace}/invitations",
                        Map.of("email", "editor@example.com", "role", "EDITOR"),
                        "$.invitation"));
    }

    @ParameterizedTest
    @MethodSource("createOnlyResources")
    void given_newResource_when_createWithoutUpdate_then_responseHasCreatedAt(
            String path, Map<String, Object> create, String resource) throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        var result =
                mvc.perform(
                        owner.post(path.replace("{workspace}", owner.workspaceId().toString()))
                                .content(Json.write(create)));

        // THEN
        result.andExpect(status().isCreated())
                .andExpect(jsonPath(resource + ".createdAt").isNotEmpty());
    }

    /** Creates the provider, template and audience a campaign needs and fills in their ids. */
    private String fixture(Api.Session owner, Map<String, Object> create) throws Exception {
        String body = Json.write(create);

        if (!body.contains("{template}")) {
            return body;
        }

        mvc.perform(owner.post("/api/v1/providers").content(Json.write(SMTP)))
                .andExpect(status().isCreated());
        UUID template =
                Bodies.id(
                        mvc.perform(
                                        owner.post("/api/v1/templates")
                                                .content(
                                                        Bodies.json(
                                                                "key",
                                                                "newsletter",
                                                                "name",
                                                                "Newsletter",
                                                                "category",
                                                                "MARKETING",
                                                                "subject",
                                                                "News",
                                                                "html",
                                                                NEWS_HTML)))
                                .andExpect(status().isCreated()));
        mvc.perform(owner.post("/api/v1/templates/{id}/publish", template))
                .andExpect(status().isOk());
        UUID audience =
                Bodies.id(
                        mvc.perform(
                                        owner.post("/api/v1/audiences")
                                                .content(
                                                        Bodies.json(
                                                                "key",
                                                                "all",
                                                                "name",
                                                                "All",
                                                                "definition",
                                                                Map.of())))
                                .andExpect(status().isCreated()));

        return body.replace("{template}", template.toString())
                .replace("{audience}", audience.toString());
    }

    private Map<String, Object> get(Api.Session owner, String path, Map<String, Object> created)
            throws Exception {
        return Bodies.read(
                mvc.perform(owner.get(path + "/{id}", created.get("id")))
                        .andExpect(status().isOk()));
    }

    private static Instant instant(Map<String, Object> body, String field) {
        return Instant.parse((String) body.get(field));
    }
}
