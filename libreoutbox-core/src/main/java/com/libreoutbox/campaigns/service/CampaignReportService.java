// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.service;

import com.libreoutbox.campaigns.api.dto.CampaignRecipientResponse;
import com.libreoutbox.campaigns.api.dto.CampaignReportResponse;
import com.libreoutbox.campaigns.entity.Campaign;
import com.libreoutbox.campaigns.entity.CampaignRecipient;
import com.libreoutbox.campaigns.mapper.CampaignMapper;
import com.libreoutbox.campaigns.model.RecipientStatus;
import com.libreoutbox.campaigns.policy.CampaignRatesPolicy;
import com.libreoutbox.campaigns.repository.CampaignRecipientRepository;
import com.libreoutbox.campaigns.repository.CampaignRepository;
import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.IdCursor;
import com.libreoutbox.common.api.ListFilters;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.PaginationProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.messaging.model.CampaignMessageStats;
import com.libreoutbox.messaging.model.MessageDeliveryState;
import com.libreoutbox.messaging.service.MessageService;
import com.libreoutbox.messaging.service.MessageStatsService;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Campaign reports from recipient rows and the campaign's message statistics (which survive content
 * retention and contact erasure). Test sends have no campaign id and are never counted.
 */
@Service
@RequiredArgsConstructor
public class CampaignReportService {
    private final CampaignRepository campaigns;
    private final CampaignRecipientRepository recipients;
    private final MessageStatsService stats;
    private final MessageService messages;
    private final ContactService contacts;
    private final PaginationProperties pagination;

    @Transactional(readOnly = true)
    public CampaignReportResponse report(UUID workspaceId, UUID campaignId) {
        Campaign campaign = require(workspaceId, campaignId);
        Map<RecipientStatus, Long> byStatus = recipientCounts(workspaceId, campaignId);
        CampaignMessageStats messages = stats.campaignStats(workspaceId, campaignId);
        long skippedWithoutMessage =
                recipients.countByWorkspaceIdAndCampaignIdAndStatusAndMessageIdIsNull(
                        workspaceId, campaignId, RecipientStatus.SKIPPED);
        long submitted = messages.sent() + messages.failed();
        // Providers without delivery feedback (SMTP) count a submission as delivered.
        long delivered = messages.delivered();
        long complained = messages.complained();

        return new CampaignReportResponse(
                campaignId,
                campaign.getStatus(),
                campaign.getExpectedRecipients(),
                byStatus.values().stream().mapToLong(Long::longValue).sum(),
                byStatus.getOrDefault(RecipientStatus.PENDING, 0L),
                messages.queued() + messages.sending(),
                messages.sent(),
                messages.failed(),
                skippedWithoutMessage + messages.suppressed(),
                byStatus.getOrDefault(RecipientStatus.CANCELLED, 0L) + messages.cancelled(),
                submitted,
                delivered,
                messages.humanOpened(),
                messages.clicked(),
                messages.bounced(),
                complained,
                messages.unsubscribed(),
                CampaignRatesPolicy.rates(
                        submitted,
                        delivered,
                        messages.bounced(),
                        complained,
                        messages.humanOpened(),
                        messages.clicked(),
                        messages.unsubscribed()));
    }

    /** A page of recipients in capture order with their contacts' current addresses. */
    @Transactional(readOnly = true)
    public PageResponse<CampaignRecipientResponse> recipients(
            UUID workspaceId, UUID campaignId, RecipientStatus status, Pageable pageable) {
        require(workspaceId, campaignId);
        Page<CampaignRecipient> page =
                status == null
                        ? recipients.findByWorkspaceIdAndCampaignId(
                                workspaceId, campaignId, pageable)
                        : recipients.findByWorkspaceIdAndCampaignIdAndStatus(
                                workspaceId, campaignId, status, pageable);

        Map<UUID, ContactSnapshot> contactsById = contactsOf(workspaceId, page.getContent());
        Map<UUID, MessageDeliveryState> states = deliveryStates(workspaceId, page.getContent());

        return PageResponse.of(page, recipient -> toResponse(recipient, contactsById, states));
    }

    /**
     * A cursor page of recipients in capture (id) order with their contacts' current addresses and
     * their messages' delivery states, read with ix_campaign_recipients_campaign_id or
     * ix_campaign_recipients_status_id and four queries per page; never counted (the report has the
     * totals per status).
     */
    @Transactional(readOnly = true)
    public PageResponse<CampaignRecipientResponse> recipients(
            UUID workspaceId,
            UUID campaignId,
            @Nullable RecipientStatus status,
            CursorRequest paging) {
        require(workspaceId, campaignId);
        int limit = paging.limit(pagination);
        UUID after = IdCursor.parse(paging.cursor());
        Specification<CampaignRecipient> filter =
                ListFilters.inWorkspace(
                        workspaceId,
                        ListFilters.equalTo("campaignId", campaignId),
                        ListFilters.equalTo("status", status),
                        after == null ? null : idAfter(after));
        List<CampaignRecipient> found =
                recipients.findBy(
                        filter,
                        query ->
                                query.sortBy(Sort.by(Sort.Direction.ASC, "id"))
                                        .limit(limit + 1)
                                        .all());
        boolean hasNext = found.size() > limit;
        List<CampaignRecipient> page = hasNext ? found.subList(0, limit) : found;
        Map<UUID, ContactSnapshot> contactsById = contactsOf(workspaceId, page);
        Map<UUID, MessageDeliveryState> states = deliveryStates(workspaceId, page);

        return PageResponse.keyset(
                page.stream()
                        .map(recipient -> toResponse(recipient, contactsById, states))
                        .toList(),
                limit,
                hasNext ? IdCursor.encode(page.getLast().getId()) : null);
    }

    private static Specification<CampaignRecipient> idAfter(UUID after) {
        return (root, query, cb) -> cb.greaterThan(root.<UUID>get("id"), after);
    }

    private static CampaignRecipientResponse toResponse(
            CampaignRecipient recipient,
            Map<UUID, ContactSnapshot> contactsById,
            Map<UUID, MessageDeliveryState> states) {
        return CampaignMapper.toResponse(
                recipient,
                email(contactsById, recipient),
                recipient.getMessageId() == null ? null : states.get(recipient.getMessageId()));
    }

    /** The delivery states of the messages of a page of recipients, in two queries. */
    private Map<UUID, MessageDeliveryState> deliveryStates(
            UUID workspaceId, List<CampaignRecipient> page) {
        return messages.deliveryStates(
                workspaceId,
                page.stream()
                        .map(CampaignRecipient::getMessageId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet()));
    }

    /** The contacts of a page of recipients, in one query. */
    private Map<UUID, ContactSnapshot> contactsOf(UUID workspaceId, List<CampaignRecipient> page) {
        return contacts.findAll(
                workspaceId,
                page.stream()
                        .map(CampaignRecipient::getContactId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet()));
    }

    private static @Nullable String email(
            Map<UUID, ContactSnapshot> contactsById, CampaignRecipient recipient) {
        ContactSnapshot contact =
                recipient.getContactId() == null
                        ? null
                        : contactsById.get(recipient.getContactId());

        return contact == null ? null : contact.email();
    }

    private Map<RecipientStatus, Long> recipientCounts(UUID workspaceId, UUID campaignId) {
        Map<RecipientStatus, Long> counts = new EnumMap<>(RecipientStatus.class);
        recipients
                .countByStatus(workspaceId, campaignId)
                .forEach(count -> counts.put(count.status(), count.recipients()));

        return counts;
    }

    private Campaign require(UUID workspaceId, UUID campaignId) {
        return campaigns
                .findByIdAndWorkspaceId(campaignId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("Campaign"));
    }
}
