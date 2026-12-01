// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import com.libreoutbox.common.directory.WorkspaceDirectory;
import com.libreoutbox.common.directory.WorkspaceDirectory.WorkspaceInfo;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.security.Authz;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.providers.service.ProviderResolver;
import com.libreoutbox.spi.usage.UsageGate;
import com.libreoutbox.spi.usage.UsageLimitExceededException;
import com.libreoutbox.spi.usage.UsageMeter;
import com.libreoutbox.templates.api.dto.PreviewTemplateRequest;
import com.libreoutbox.templates.api.dto.TemplatePreviewResponse;
import com.libreoutbox.templates.api.dto.TemplateTestResponse;
import com.libreoutbox.templates.api.dto.TestTemplateRequest;
import com.libreoutbox.templates.model.RenderedParts;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Renders drafts with sample data through the renderer service (with the current revisions of the
 * partials they use) and sends test emails through the workspace's default provider. Test sends are
 * synchronous, marked {@code [Test]} and count as one email against the workspace's usage
 * allowance.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TemplatePreviewService {
    static final String TEST_PREFIX = "[Test] ";
    private static final String CONTACTS_READ = "contacts:read";

    private final TemplateRenderSources sources;
    private final TemplateRenderingService rendering;
    private final TemplateVariables variables;
    private final ProviderResolver providers;
    private final UsageGate usage;
    private final WorkspaceDirectory workspaces;
    private final ContactService contacts;
    private final Authz authz;

    public TemplatePreviewResponse preview(
            UUID workspaceId, UUID templateId, PreviewTemplateRequest request) {
        RenderedParts parts =
                renderDraft(
                        workspaceId,
                        templateId,
                        contact(workspaceId, request.contact(), request.contactId()),
                        request.data());

        return new TemplatePreviewResponse(parts.subject(), parts.html(), parts.text());
    }

    public TemplateTestResponse test(
            UUID workspaceId, UUID templateId, TestTemplateRequest request) {
        RenderedParts parts =
                renderDraft(
                        workspaceId,
                        templateId,
                        contact(workspaceId, request.contact(), request.contactId()),
                        request.data());
        EmailConnection provider = providers.resolve(workspaceId, null);
        consumeUsage(workspaceId);
        String reference = UUID.randomUUID().toString();
        OutboundEmail email =
                OutboundEmail.from(
                        provider,
                        reference,
                        request.to().trim(),
                        TEST_PREFIX + parts.subject(),
                        parts.html(),
                        parts.text(),
                        Map.of(OutboundEmail.MESSAGE_ID, messageId(provider, reference)));

        return switch (providers.sendNow(provider, email)) {
            case SendResult.Accepted accepted ->
                    new TemplateTestResponse(
                            true, null, "The test email was accepted for delivery.");
            case SendResult.Failed failed -> {
                log.info("Template test send failed with {}", failed.failure().code());

                yield new TemplateTestResponse(
                        false, failed.failure().code(), failed.failure().message());
            }
        };
    }

    private RenderedParts renderDraft(
            UUID workspaceId,
            UUID templateId,
            Map<String, Object> contact,
            Map<String, Object> data) {
        return rendering.renderParts(
                sources.draft(workspaceId, templateId),
                variables.forPreview(workspaceId, contact, data));
    }

    /**
     * The {@code contact} variables: those of an existing contact when {@code contactId} is given
     * (which reads the contact's data, so the caller also needs {@code contacts:read}), otherwise
     * the sample contact.
     */
    private Map<String, Object> contact(
            UUID workspaceId, Map<String, Object> sample, UUID contactId) {
        if (contactId == null) {
            return sample;
        }

        if (sample != null) {
            throw ApiException.invalidField(
                    "contactId", "INVALID", "cannot be combined with a sample contact");
        }

        requireContactAccess();

        return contacts.find(workspaceId, contactId)
                .map(contacts::variables)
                .orElseThrow(() -> ApiException.notFound("Contact"));
    }

    private void requireContactAccess() {
        if (!authz.can(CONTACTS_READ)) {
            throw ApiException.forbidden(
                    "Rendering for an existing contact requires the contacts:read permission.");
        }
    }

    private void consumeUsage(UUID workspaceId) {
        String billingRef =
                workspaces.find(workspaceId).map(WorkspaceInfo::billingRef).orElse(null);

        try {
            usage.consume(billingRef, UsageMeter.EMAILS, 1, "template-test:" + UUID.randomUUID());
        } catch (UsageLimitExceededException exception) {
            throw new ApiException(ErrorCode.USAGE_LIMIT_REACHED, exception.getMessage());
        }
    }

    private static String messageId(EmailConnection provider, String reference) {
        return "<" + reference + "@" + OutboundEmail.domainOf(provider.fromEmail()) + ">";
    }
}
