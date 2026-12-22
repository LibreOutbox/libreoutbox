// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.support.Api;
import com.libreoutbox.support.IntegrationTest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The MCP tools that mirror the dashboard: contacts, templates with layouts and partials,
 * sequences, providers, webhook endpoints, search and the audit log, called through the MCP
 * endpoint with an OAuth token, as an assistant does.
 */
class McpToolsParityIntegrationTest extends IntegrationTest {
    private static final String[] SCOPES = {
        "templates:read",
        "templates:write",
        "templates:publish",
        "sequences:read",
        "sequences:write",
        "sequences:publish",
        "providers:read",
        "providers:manage",
        "webhooks:read",
        "webhooks:manage",
        "contacts:read",
        "contacts:write",
        "events:read",
        "audit:read",
        "messages:read",
        "messages:send"
    };

    private Api.Session owner;
    private String token;

    @BeforeEach
    void connect() throws Exception {
        owner = api.setup("owner@example.com");
        token = (String) oauth.connect(owner, SCOPES).get("access_token");
    }

    @Test
    void given_layoutAndPartial_when_templateUsesThem_then_previewPublishAndRevisionsWork()
            throws Exception {
        // GIVEN
        Map<String, Object> footer =
                ok(
                        "create_partial",
                        Map.of(
                                "partial",
                                Map.of(
                                        "key", "footer",
                                        "name", "Footer",
                                        "content", "<p>Sent by {{workspace.name}}</p>")));
        ok(
                "create_partial",
                Map.of(
                        "partial",
                        Map.of(
                                "key",
                                "base",
                                "name",
                                "Base layout",
                                "content",
                                "<div class=\"frame\">{{> @partial-block}}{{> footer}}</div>")));

        // WHEN
        Map<String, Object> template =
                ok(
                        "create_template",
                        Map.of(
                                "template",
                                Map.of(
                                        "key", "welcome",
                                        "name", "Welcome",
                                        "category", "TRANSACTIONAL",
                                        "subject", "Welcome",
                                        "html", "{{#> base}}<p>Hello there</p>{{/base}}")));
        String templateId = (String) template.get("id");
        Map<String, Object> preview = ok("preview_template", Map.of("templateId", templateId));
        ok("publish_template", Map.of("templateId", templateId));
        Map<String, Object> revisions =
                ok("list_template_revisions", Map.of("templateId", templateId));
        String revisionId = (String) first(revisions).get("id");
        Map<String, Object> revision =
                ok(
                        "get_template_revision",
                        Map.of("templateId", templateId, "revisionId", revisionId));
        String footerId = (String) footer.get("id");
        ok(
                "update_partial",
                Map.of(
                        "partialId",
                        footerId,
                        "changes",
                        Map.of("content", "<p>Regards, {{workspace.name}}</p>")));
        Map<String, Object> partialRevisions =
                ok("list_partial_revisions", Map.of("partialId", footerId));
        Map<String, Object> inUse = call("delete_partial", Map.of("partialId", footerId));

        // THEN
        assertThat(preview.toString()).contains("Hello there").contains("Sent by Acme");
        assertThat(revision.toString()).contains("{{#> base}}").contains("footer");
        assertThat((List<?>) partialRevisions.get("items")).hasSize(2);
        assertThat(inUse.get("isError")).isEqualTo(true);
        assertThat(inUse.toString()).contains("CONFLICT");
        assertThat(ok("list_partials", Map.of()).toString()).contains("base").contains("footer");
        ok("delete_template", Map.of("templateId", templateId));
        assertThat(call("get_template", Map.of("templateId", templateId)).toString())
                .contains("NOT_FOUND");
    }

    @Test
    void given_sequenceDefinition_when_validatedCreatedPublishedAndArchived_then_likeTheRestApi()
            throws Exception {
        // GIVEN
        Map<String, Object> template =
                ok(
                        "create_template",
                        Map.of(
                                "template",
                                Map.of(
                                        "key", "tip",
                                        "name", "Tip",
                                        "category", "TRANSACTIONAL",
                                        "subject", "A tip",
                                        "html", "<p>Tip</p>")));
        ok("publish_template", Map.of("templateId", template.get("id")));
        Map<String, Object> definition = new LinkedHashMap<>();
        definition.put("trigger", Map.of("type", "EVENT", "event", "user.signed_up"));
        definition.put("start", "wait");
        definition.put(
                "steps",
                Map.of(
                        "wait",
                        Map.of("type", "DELAY", "duration", "P1D", "next", "tip"),
                        "tip",
                        Map.of("type", "SEND_EMAIL", "template", "tip")));

        // WHEN
        Map<String, Object> invalid =
                ok(
                        "validate_sequence",
                        Map.of(
                                "definition",
                                Map.of(
                                        "trigger",
                                        Map.of("type", "EVENT", "event", "user.signed_up"),
                                        "start",
                                        "missing",
                                        "steps",
                                        Map.of("a", Map.of("type", "DELAY")))));
        Map<String, Object> valid = ok("validate_sequence", Map.of("definition", definition));
        Map<String, Object> created =
                ok(
                        "create_sequence",
                        Map.of(
                                "sequence",
                                Map.of(
                                        "key",
                                        "onboarding",
                                        "name",
                                        "Onboarding",
                                        "definition",
                                        definition)));
        String sequenceId = (String) created.get("id");
        Map<String, Object> published = ok("publish_sequence", Map.of("sequenceId", sequenceId));
        Map<String, Object> versions =
                ok("list_sequence_versions", Map.of("sequenceId", sequenceId));
        ok("delete_sequence", Map.of("sequenceId", sequenceId));

        // THEN
        assertThat(invalid.get("valid")).isEqualTo(false);
        assertThat(valid.get("valid")).isEqualTo(true);
        assertThat(published.get("status")).isEqualTo("ACTIVE");
        assertThat((List<?>) versions.get("items")).hasSize(1);
        assertThat(ok("get_sequence", Map.of("sequenceId", sequenceId)).get("status"))
                .isEqualTo("ARCHIVED");
    }

    @Test
    void given_providerWithSecret_when_managedThroughMcp_then_secretsAreNeverReturned()
            throws Exception {
        // GIVEN
        Map<String, Object> smtp =
                Map.of(
                        "host",
                        "localhost",
                        "port",
                        2525,
                        "security",
                        "NONE",
                        "username",
                        "apikey",
                        "password",
                        "s3cret-password-value");

        // WHEN
        Map<String, Object> created =
                ok(
                        "create_provider",
                        Map.of(
                                "provider",
                                Map.of(
                                        "name",
                                        "Main",
                                        "type",
                                        "SMTP",
                                        "fromEmail",
                                        "hello@example.com",
                                        "smtp",
                                        smtp)));
        Map<String, Object> console =
                ok(
                        "create_provider",
                        Map.of(
                                "provider",
                                Map.of(
                                        "name",
                                        "Dev",
                                        "type",
                                        "CONSOLE",
                                        "fromEmail",
                                        "dev@example.com")));
        Map<String, Object> madeDefault =
                ok("set_default_provider", Map.of("providerId", console.get("id")));
        Map<String, Object> test =
                call(
                        "send_provider_test",
                        Map.of("providerId", console.get("id"), "to", "me@example.com"));
        Map<String, Object> listed = ok("list_providers", Map.of());
        Map<String, Object> types = ok("list_provider_types", Map.of());
        ok("delete_provider", Map.of("providerId", created.get("id")));

        // THEN
        assertThat(created.toString())
                .doesNotContain("s3cret-password-value")
                .contains("passwordConfigured=true");
        assertThat(listed.toString()).doesNotContain("s3cret-password-value");
        assertThat(madeDefault.get("default")).isEqualTo(true);
        assertThat(test.toString()).contains("success=true");
        assertThat(types.toString()).contains("SMTP");
        assertThat(((List<?>) ok("list_providers", Map.of()).get("items"))).hasSize(1);
    }

    @Test
    void given_webhookEndpointWithSecret_when_managedThroughMcp_then_secretIsWriteOnly()
            throws Exception {
        // GIVEN
        Map<String, Object> endpoint =
                Map.of(
                        "key",
                        "crm",
                        "name",
                        "CRM",
                        "url",
                        "http://localhost:8099/hook",
                        "signingSecret",
                        "a-very-secret-signing-key-of-32-chars");

        // WHEN
        Map<String, Object> created = ok("create_webhook_endpoint", Map.of("endpoint", endpoint));
        String id = (String) created.get("id");
        Map<String, Object> updated =
                ok(
                        "update_webhook_endpoint",
                        Map.of("endpointId", id, "changes", Map.of("name", "CRM hooks")));
        Map<String, Object> listed = ok("list_webhook_endpoints", Map.of("search", "cr"));
        ok("delete_webhook_endpoint", Map.of("endpointId", id));

        // THEN
        assertThat(created.get("signingSecretConfigured")).isEqualTo(true);
        assertThat(created.toString() + updated + listed)
                .doesNotContain("a-very-secret-signing-key-of-32-chars");
        assertThat(updated.get("name")).isEqualTo("CRM hooks");
        assertThat((List<?>) listed.get("items")).hasSize(1);
        assertThat(call("get_webhook_endpoint", Map.of("endpointId", id)).toString())
                .contains("NOT_FOUND");
    }

    @Test
    void given_sentEmail_when_contactUnsubscribed_then_emailAndEventNameEachOther()
            throws Exception {
        // GIVEN
        ok(
                "create_provider",
                Map.of(
                        "provider",
                        Map.of(
                                "name", "Dev",
                                "type", "CONSOLE",
                                "fromEmail", "dev@example.com")));
        Map<String, Object> template =
                ok(
                        "create_template",
                        Map.of(
                                "template",
                                Map.of(
                                        "key", "receipt",
                                        "name", "Receipt",
                                        "category", "TRANSACTIONAL",
                                        "subject", "Your receipt",
                                        "html", "<p>Receipt</p>")));
        ok("publish_template", Map.of("templateId", template.get("id")));
        Object contactId =
                ok(
                                "create_contact",
                                Map.of(
                                        "contact",
                                        Map.of("email", "ada@example.com", "subscribed", true)))
                        .get("id");
        Object messageId =
                ok(
                                "send_transactional_email",
                                Map.of(
                                        "template", "receipt",
                                        "to", Map.of("contactId", contactId),
                                        "idempotencyKey", "receipt-1"))
                        .get("id");

        // WHEN
        Map<String, Object> contact =
                ok("unsubscribe_contact", Map.of("contactId", contactId, "messageId", messageId));
        Map<String, Object> repeated = ok("unsubscribe_contact", Map.of("contactId", contactId));

        // THEN
        assertThat(contact.get("subscribed")).isEqualTo(false);
        assertThat(repeated.get("subscribed")).isEqualTo(false);
        Map<String, Object> events = ok("list_events", Map.of("name", "contact.unsubscribed"));
        assertThat((List<?>) events.get("items")).hasSize(1);
        assertThat(first(events).get("data"))
                .isEqualTo(Map.of("source", "MCP", "messageId", messageId));
        assertThat(ok("get_email_lifecycle", Map.of("messageId", messageId)).toString())
                .contains("UNSUBSCRIBED");
    }

    @Test
    void given_secondProvider_when_sendingThroughIt_then_emailUsesIt() throws Exception {
        // GIVEN
        consoleProvider("Default");
        Object second = consoleProvider("Second").get("id");
        Map<String, Object> template = transactionalTemplate("receipt", "<p>Receipt</p>");
        ok("publish_template", Map.of("templateId", template.get("id")));

        // WHEN
        Object messageId =
                ok(
                                "send_transactional_email",
                                Map.of(
                                        "template",
                                        "receipt",
                                        "to",
                                        Map.of("email", "ada@example.com"),
                                        "idempotencyKey",
                                        "receipt-1",
                                        "providerId",
                                        second))
                        .get("id");

        // THEN
        assertThat(ok("get_email_status", Map.of("messageId", messageId)).get("providerId"))
                .isEqualTo(second);
    }

    @Test
    void given_template_when_previewContextIsSet_then_itIsSharedAndListsItsVariables()
            throws Exception {
        // GIVEN
        Object templateId =
                transactionalTemplate("receipt", "<p>Order {{data.order.id}}</p>").get("id");
        Object contactId =
                ok(
                                "create_contact",
                                Map.of(
                                        "contact",
                                        Map.of(
                                                "email",
                                                "ada@example.com",
                                                "attributes",
                                                Map.of("plan", "pro"))))
                        .get("id");
        Map<String, Object> data = Map.of("order", Map.of("id", "A-17"));

        // WHEN
        Map<String, Object> empty =
                ok("get_template_preview_context", Map.of("templateId", templateId));
        ok(
                "set_template_preview_context",
                Map.of("templateId", templateId, "contactId", contactId, "data", data));
        Map<String, Object> saved =
                ok("get_template_preview_context", Map.of("templateId", templateId));
        Map<String, Object> variables =
                ok("get_template_variables", Map.of("templateId", templateId));

        // THEN
        assertThat(empty.get("data")).isEqualTo(Map.of());
        assertThat(saved.get("contactId")).isEqualTo(contactId);
        assertThat(saved.get("data")).isEqualTo(data);
        assertThat(variables.toString())
                .contains("contact.attributes.plan")
                .contains("data.order.id")
                .doesNotContain("A-17");
    }

    @Test
    void given_activity_when_searchingAndReadingTheAuditLog_then_hitsAndEventsAreReturned()
            throws Exception {
        // GIVEN
        Map<String, Object> template =
                ok(
                        "create_template",
                        Map.of(
                                "template",
                                Map.of(
                                        "key", "invoice",
                                        "name", "Invoice",
                                        "category", "TRANSACTIONAL",
                                        "subject", "Your invoice",
                                        "html", "<p>Invoice</p>")));
        ok("publish_template", Map.of("templateId", template.get("id")));

        // WHEN
        Map<String, Object> hits = ok("search_workspace", Map.of("query", "invoice"));
        Map<String, Object> audit = ok("list_audit_events", Map.of("size", 50));

        // THEN
        assertThat(hits.toString()).contains("invoice");
        assertThat(audit.toString())
                .contains("template.published")
                .contains("clientName=Test client")
                .contains("owner@example.com");
    }

    private Map<String, Object> consoleProvider(String name) throws Exception {
        return ok(
                "create_provider",
                Map.of(
                        "provider",
                        Map.of("name", name, "type", "CONSOLE", "fromEmail", "dev@example.com")));
    }

    private Map<String, Object> transactionalTemplate(String key, String html) throws Exception {
        return ok(
                "create_template",
                Map.of(
                        "template",
                        Map.of(
                                "key", key,
                                "name", key,
                                "category", "TRANSACTIONAL",
                                "subject", "Your " + key,
                                "html", html)));
    }

    private Map<String, Object> call(String tool, Map<String, Object> arguments) throws Exception {
        return oauth.callTool(token, tool, owner.workspaceId(), arguments);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> ok(String tool, Map<String, Object> arguments) throws Exception {
        Map<String, Object> result = call(tool, arguments);
        assertThat(result.get("isError")).as(tool + ": " + result).isEqualTo(false);

        return (Map<String, Object>) result.get("structuredContent");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> first(Map<String, Object> page) {
        return ((List<Map<String, Object>>) page.get("items")).getFirst();
    }
}
