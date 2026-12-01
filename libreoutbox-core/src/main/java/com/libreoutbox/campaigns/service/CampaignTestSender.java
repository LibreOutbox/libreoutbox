// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.service;

import com.libreoutbox.campaigns.api.dto.CampaignTestResultResponse;
import com.libreoutbox.campaigns.entity.Campaign;
import com.libreoutbox.common.directory.WorkspaceDirectory;
import com.libreoutbox.common.directory.WorkspaceDirectory.WorkspaceInfo;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.links.EmailLinks;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.providers.service.ProviderResolver;
import com.libreoutbox.spi.usage.UsageGate;
import com.libreoutbox.spi.usage.UsageLimitExceededException;
import com.libreoutbox.spi.usage.UsageMeter;
import com.libreoutbox.templates.model.RenderedEmail;
import com.libreoutbox.templates.service.TemplateRenderingService;
import com.libreoutbox.templates.service.TemplateVariables;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Sends a campaign test copy to an address that belongs to no contact: rendered for a transient
 * contact with only that address and a placeholder unsubscribe link, marked {@code [Test]}, sent
 * synchronously and counted as one email against the workspace's usage allowance. No message is
 * stored, so nothing is tracked or counted in reports.
 */
@Slf4j
@Component
public class CampaignTestSender {
    static final String TEST_PREFIX = "[Test] ";

    private final TemplateRenderingService templates;
    private final ProviderResolver providers;
    private final UsageGate usage;
    private final WorkspaceDirectory workspaces;
    private final EmailLinks links;

    public CampaignTestSender(
            TemplateRenderingService templates,
            ProviderResolver providers,
            UsageGate usage,
            WorkspaceDirectory workspaces,
            EmailLinks links) {
        this.templates = templates;
        this.providers = providers;
        this.usage = usage;
        this.workspaces = workspaces;
        this.links = links;
    }

    public CampaignTestResultResponse send(Campaign campaign, UUID revisionId, String email) {
        UUID workspaceId = campaign.getWorkspaceId();

        try {
            RenderedEmail rendered =
                    templates.renderRevision(workspaceId, revisionId, variables(campaign, email));
            EmailConnection provider = providers.resolve(workspaceId, campaign.getProviderId());
            consumeUsage(workspaceId);
            SendResult result = providers.sendNow(provider, outbound(provider, email, rendered));

            if (result instanceof SendResult.Failed failure) {
                log.info("Campaign test send failed with {}", failure.failure().code());

                return failed(email, failure.failure().code());
            }

            return new CampaignTestResultResponse(email, null, null, "SENT", null);
        } catch (ApiException exception) {
            return failed(email, exception.code().name());
        }
    }

    private Map<String, Object> variables(Campaign campaign, String email) {
        Map<String, Object> variables =
                new LinkedHashMap<>(CampaignMessageFactory.variables(campaign));
        variables.put(
                TemplateVariables.CONTACT,
                Map.of("email", email, "subscribed", true, "attributes", Map.of()));
        variables.put(TemplateVariables.DATA, campaign.getData());
        variables.put(
                TemplateVariables.UNSUBSCRIBE_URL,
                links.previewUnsubscribe(campaign.getWorkspaceId()));

        return variables;
    }

    private void consumeUsage(UUID workspaceId) {
        String billingRef =
                workspaces.find(workspaceId).map(WorkspaceInfo::billingRef).orElse(null);

        try {
            usage.consume(billingRef, UsageMeter.EMAILS, 1, "campaign-test:" + UUID.randomUUID());
        } catch (UsageLimitExceededException exception) {
            throw new ApiException(ErrorCode.USAGE_LIMIT_REACHED, exception.getMessage());
        }
    }

    private static OutboundEmail outbound(
            EmailConnection provider, String email, RenderedEmail rendered) {
        String reference = UUID.randomUUID().toString();
        String messageId =
                "<" + reference + "@" + OutboundEmail.domainOf(provider.fromEmail()) + ">";

        return OutboundEmail.from(
                provider,
                reference,
                email,
                TEST_PREFIX + rendered.subject(),
                rendered.html(),
                rendered.text(),
                Map.of(OutboundEmail.MESSAGE_ID, messageId));
    }

    private static CampaignTestResultResponse failed(String email, String code) {
        return new CampaignTestResultResponse(email, null, null, "FAILED", code);
    }
}
