// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.service;

import com.libreoutbox.campaigns.api.dto.CampaignTestResponse;
import com.libreoutbox.campaigns.api.dto.CampaignTestResultResponse;
import com.libreoutbox.campaigns.api.dto.TestCampaignRequest;
import com.libreoutbox.campaigns.entity.Campaign;
import com.libreoutbox.campaigns.repository.CampaignRepository;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.validation.EmailAddresses;
import com.libreoutbox.contacts.model.ContactReference;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.messaging.model.EnqueueResult;
import com.libreoutbox.messaging.model.MessageRejectedException;
import com.libreoutbox.messaging.service.MessageService;
import com.libreoutbox.providers.service.ProviderResolver;
import com.libreoutbox.templates.model.TemplateSummary;
import com.libreoutbox.templates.service.TemplateRenderingService;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends test copies of a campaign: the pinned template revision of a launched campaign, otherwise
 * the template's published revision, with the campaign's data. An address of an existing contact is
 * rendered for that contact and queued as a {@code TEST} message (subject to its consent and
 * suppression, like the real send); any other address gets a copy rendered for a transient contact
 * with only that address, sent right away. Test copies are never tracked and never count in
 * campaign reports.
 */
@Service
public class CampaignTestService {
    private final CampaignRepository campaigns;
    private final TemplateRenderingService templates;
    private final ProviderResolver providers;
    private final ContactService contacts;
    private final MessageService messages;
    private final CampaignTestSender sender;
    private final TransactionTemplate transaction;

    public CampaignTestService(
            CampaignRepository campaigns,
            TemplateRenderingService templates,
            ProviderResolver providers,
            ContactService contacts,
            MessageService messages,
            CampaignTestSender sender,
            PlatformTransactionManager transactionManager) {
        this.campaigns = campaigns;
        this.templates = templates;
        this.providers = providers;
        this.contacts = contacts;
        this.messages = messages;
        this.sender = sender;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Sends one test copy per distinct address.
     *
     * @throws ApiException {@code NOT_FOUND}, or {@code PRECONDITION_FAILED} when the template is
     *     not published or the provider cannot be used
     */
    public CampaignTestResponse test(
            UUID workspaceId, UUID campaignId, TestCampaignRequest request) {
        Campaign campaign =
                campaigns
                        .findByIdAndWorkspaceId(campaignId, workspaceId)
                        .orElseThrow(() -> ApiException.notFound("Campaign"));
        TemplateSummary template = requireTemplate(campaign);
        UUID revisionId =
                campaign.isLaunched()
                        ? campaign.getTemplateRevisionId()
                        : template.publishedRevisionId();
        requireProvider(campaign);

        List<CampaignTestResultResponse> results =
                request.emails().stream()
                        .map(EmailAddresses::normalize)
                        .distinct()
                        .map(email -> testOne(campaign, template.key(), revisionId, email))
                        .toList();

        return new CampaignTestResponse(results);
    }

    private CampaignTestResultResponse testOne(
            Campaign campaign, String templateKey, UUID revisionId, String email) {
        Optional<ContactSnapshot> contact = findContact(campaign.getWorkspaceId(), email);

        if (contact.isEmpty()) {
            return sender.send(campaign, revisionId, email);
        }

        try {
            EnqueueResult result =
                    transaction.execute(tx ->
                            messages.enqueue(
                                    CampaignMessageFactory.test(
                                            campaign,
                                            templateKey,
                                            revisionId,
                                            contact.get().id())));

            return new CampaignTestResultResponse(
                    email, contact.get().id(), result.messageId(), result.status().name(), null);
        } catch (MessageRejectedException exception) {
            return new CampaignTestResultResponse(
                    email, contact.get().id(), null, "FAILED", exception.reason().name());
        }
    }

    private Optional<ContactSnapshot> findContact(UUID workspaceId, String email) {
        try {
            return Optional.of(
                    contacts.resolve(workspaceId, ContactReference.byEmail(email), false));
        } catch (ApiException exception) {
            if (exception.code() == ErrorCode.NOT_FOUND) {
                return Optional.empty();
            }

            throw exception;
        }
    }

    private TemplateSummary requireTemplate(Campaign campaign) {
        return templates
                .find(campaign.getWorkspaceId(), campaign.getTemplateId())
                .filter(template -> campaign.isLaunched() || template.publishedRevisionId() != null)
                .orElseThrow(() ->
                        ApiException.precondition(
                                "The template no longer exists or is not published."));
    }

    private void requireProvider(Campaign campaign) {
        if (!providers.isUsable(campaign.getWorkspaceId(), campaign.getProviderId())) {
            throw ApiException.precondition(
                    "The provider does not exist or is disabled, or the workspace has"
                            + " no default provider.");
        }
    }
}
