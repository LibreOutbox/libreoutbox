// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api;

import com.libreoutbox.common.api.Pagination;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.mcp.api.dto.DeletedResponse;
import com.libreoutbox.mcp.engine.McpToolParams;
import com.libreoutbox.mcp.engine.McpToolSet;
import com.libreoutbox.providers.api.dto.CreateProviderRequest;
import com.libreoutbox.providers.api.dto.ProviderFeedbackResponse;
import com.libreoutbox.providers.api.dto.ProviderResponse;
import com.libreoutbox.providers.api.dto.ProviderTestResponse;
import com.libreoutbox.providers.api.dto.ProviderTypeResponse;
import com.libreoutbox.providers.api.dto.UpdateProviderRequest;
import com.libreoutbox.providers.service.ProviderService;
import com.libreoutbox.providers.service.ProviderTestService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * MCP tools for email providers (SMTP, Brevo, Resend, ...), the accounts LibreOutbox sends through.
 * Secrets (passwords, API keys) can be set but are never returned: results name the configured
 * secrets only, and the feedback webhook URL, which carries a token, is never returned (issuing one
 * is left to the dashboard).
 */
@Component
@Validated
@RequiredArgsConstructor
public class ProviderTools implements McpToolSet {
    private final ProviderService providers;
    private final ProviderTestService tests;

    @McpTool(
            name = "list_providers",
            title = "List email providers",
            description =
                    "List the workspace's email providers, newest first: type, sender (fromEmail,"
                            + " fromName, replyTo), status, whether it is the default, who tracks"
                            + " opens and clicks (trackingSource), the last test result and which"
                            + " secrets are configured (never their values).",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('providers:read')")
    public PageResponse<ProviderResponse> listProviders(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = McpToolParams.PAGE, required = false) @Min(0) Integer page,
            @McpToolParam(description = McpToolParams.SIZE, required = false) @Min(1) @Max(100)
                    Integer size) {
        PageResponse<ProviderResponse> found =
                providers.list(workspaceId, Pagination.newestFirst(page, size));

        return new PageResponse<>(
                found.items().stream().map(ProviderTools::withoutSecrets).toList(), found.page());
    }

    @McpTool(
            name = "get_provider",
            title = "Get email provider",
            description =
                    "Get an email provider's settings without secrets (configured secrets are"
                            + " named only).",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('providers:read')")
    public ProviderResponse getProvider(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Provider id") @NotNull UUID providerId) {
        return withoutSecrets(providers.get(workspaceId, providerId));
    }

    @McpTool(
            name = "list_provider_types",
            title = "List provider types",
            description =
                    "List the provider types this workspace can configure with the settings each"
                            + " one takes (name, whether required, whether secret) and whether the"
                            + " provider can track opens and clicks itself (engagementFeedback;"
                            + " only then may a provider use trackingSource PROVIDER), with the"
                            + " tracking source new providers of the type default to"
                            + " (defaultTrackingSource). Read it before create_provider.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('providers:read')")
    public ProviderTypes listProviderTypes(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId) {
        return new ProviderTypes(providers.providerTypes(workspaceId));
    }

    @McpTool(
            name = "create_provider",
            title = "Create email provider",
            description =
                    "Add an email provider of a type from list_provider_types, with its sender"
                            + " and settings (secret settings such as API keys or the SMTP password"
                            + " are stored encrypted and never returned). The workspace's first"
                            + " provider becomes the default that all email is sent through."
                            + " The type supplies defaultTrackingSource. LIBREOUTBOX tracks with"
                            + " LibreOutbox's own links; PROVIDER relies on the provider. Only"
                            + " pass secrets the user gave you for this purpose, and test it with"
                            + " send_provider_test. For feedback, issue the secret URL in the dashboard.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('providers:manage')")
    public ProviderResponse createProvider(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(
                            description =
                                    "name, type, fromEmail, optional fromName, replyTo, settings"
                                            + " (smtp for SMTP), maxSendsPerSecond and"
                                            + " trackingSource")
                    @Valid
                    @NotNull
                    CreateProviderRequest provider) {
        return withoutSecrets(providers.create(workspaceId, provider));
    }

    @McpTool(
            name = "update_provider",
            title = "Update email provider",
            description =
                    "Change a provider's sender, settings, rate limit, trackingSource or status"
                            + " (ACTIVE or DISABLED). Settings are merged: omitted secrets are kept, an empty"
                            + " string clears one. Changes apply to email sent from now on,"
                            + " including live campaigns and sequences; confirm with the user"
                            + " first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('providers:manage')")
    public ProviderResponse updateProvider(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Provider id") @NotNull UUID providerId,
            @McpToolParam(description = "Fields to change") @Valid @NotNull
                    UpdateProviderRequest changes) {
        return withoutSecrets(providers.update(workspaceId, providerId, changes));
    }

    @McpTool(
            name = "set_default_provider",
            title = "Make provider the default",
            description =
                    "Make a provider the workspace default: all email without an explicit"
                            + " provider is sent through it from now on. Confirm with the user"
                            + " first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('providers:manage')")
    public ProviderResponse setDefaultProvider(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Provider id") @NotNull UUID providerId) {
        return withoutSecrets(providers.makeDefault(workspaceId, providerId));
    }

    @McpTool(
            name = "delete_provider",
            title = "Delete email provider",
            description =
                    "Delete a provider and its stored secrets; when it was the default, the oldest"
                            + " remaining provider becomes the default. Cannot be undone; confirm"
                            + " with the user first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('providers:manage')")
    public DeletedResponse deleteProvider(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Provider id") @NotNull UUID providerId) {
        providers.delete(workspaceId, providerId);

        return DeletedResponse.of(providerId);
    }

    @McpTool(
            name = "send_provider_test",
            title = "Send provider test email",
            description =
                    "Send a test email through a provider to one address (ask the user which) and"
                            + " report success or a stable error code such as"
                            + " SMTP_AUTHENTICATION_FAILED. Sends a real email.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = false,
                            openWorldHint = true))
    @PreAuthorize("@authz.can('providers:manage')")
    public ProviderTestResponse sendProviderTest(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Provider id") @NotNull UUID providerId,
            @McpToolParam(description = "Recipient address") @NotBlank @Email @Size(max = 320)
                    String to) {
        return tests.test(workspaceId, providerId, to.trim());
    }

    /** The provider types a workspace can configure. */
    public record ProviderTypes(List<ProviderTypeResponse> types) {}

    /** The provider without the feedback webhook URL, which carries a secret token. */
    static ProviderResponse withoutSecrets(ProviderResponse provider) {
        ProviderFeedbackResponse feedback = provider.feedback();

        return new ProviderResponse(
                provider.id(),
                provider.name(),
                provider.type(),
                provider.fromEmail(),
                provider.fromName(),
                provider.replyTo(),
                provider.smtp(),
                provider.settings(),
                provider.configuredSecrets(),
                provider.maxSendsPerSecond(),
                feedback == null
                        ? null
                        : new ProviderFeedbackResponse(
                                feedback.supported(), feedback.configured(), null),
                provider.trackingSource(),
                provider.isDefault(),
                provider.status(),
                provider.lastTestedAt(),
                provider.lastTestSucceeded(),
                provider.createdAt(),
                provider.updatedAt());
    }
}
