// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.repository;

import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.MessageStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * Messages. Lookups are scoped to a workspace, except the lookups by token hash used by the public
 * unsubscribe and tracking endpoints, where the unguessable token is the credential, and the batch
 * lookup by ids of a delivery batch whose entries were claimed for one workspace.
 */
public interface MessageRepository
        extends JpaRepository<Message, UUID>, JpaSpecificationExecutor<Message> {
    /** Lock timeout hint value for {@code SKIP LOCKED} (honoured by PostgreSQL). */
    String SKIP_LOCKED = "-2";

    Optional<Message> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Message> findLockedByIdAndWorkspaceId(UUID id, UUID workspaceId);

    Optional<Message> findByWorkspaceIdAndIdempotencyKey(UUID workspaceId, String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Message> findLockedByTrackingTokenHash(String trackingTokenHash);

    Optional<Message> findByUnsubscribeTokenHash(String unsubscribeTokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Message> findLockedByUnsubscribeTokenHash(String unsubscribeTokenHash);

    List<Message> findByWorkspaceIdAndIdIn(UUID workspaceId, Collection<UUID> ids);

    List<Message> findByWorkspaceIdAndIdempotencyKeyIn(
            UUID workspaceId, Collection<String> idempotencyKeys);

    /** The message a provider's feedback refers to by the id returned on submission. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Message> findFirstByWorkspaceIdAndProviderIdAndProviderMessageId(
            UUID workspaceId, UUID providerId, String providerMessageId);

    /**
     * Cancels a campaign's queued messages whose queue entries were removed; claimed ones (still in
     * the queue) finish normally.
     */
    @Modifying
    @Query(
            "update Message m set m.status = :cancelled, m.errorCode = :errorCode,"
                    + " m.nextAttemptAt = null, m.renderData = null, m.version = m.version + 1"
                    + " where m.workspaceId = :workspaceId and m.campaignId = :campaignId"
                    + " and m.status = :queued and not exists"
                    + " (select e.messageId from DeliveryQueueEntry e where e.messageId = m.id)")
    int cancelQueuedForCampaign(
            UUID workspaceId,
            UUID campaignId,
            String errorCode,
            MessageStatus queued,
            MessageStatus cancelled);

    /** Cancels an erased contact's queued messages whose queue entries were removed. */
    @Modifying
    @Query(
            "update Message m set m.status = :cancelled, m.errorCode = :errorCode,"
                    + " m.nextAttemptAt = null, m.renderData = null, m.version = m.version + 1"
                    + " where m.workspaceId = :workspaceId and m.contactId = :contactId"
                    + " and m.status = :queued and not exists"
                    + " (select e.messageId from DeliveryQueueEntry e where e.messageId = m.id)")
    int cancelQueuedForContact(
            UUID workspaceId,
            UUID contactId,
            String errorCode,
            MessageStatus queued,
            MessageStatus cancelled);

    /** Removes the personal data of an erased contact from its messages (GDPR erasure). */
    @Modifying
    @Query(
            "update Message m set m.contactId = null, m.recipient = null, m.subject = null,"
                    + " m.renderData = null, m.links = null, m.version = m.version + 1"
                    + " where m.workspaceId = :workspaceId and m.contactId = :contactId")
    int eraseContact(UUID workspaceId, UUID contactId);

    /** Final messages created before the cutoff whose content has not been cleared yet. */
    @Query(
            "select m.id from Message m where m.createdAt < :cutoff and m.status in :statuses"
                    + " and (m.renderData is not null or m.links is not null)")
    List<UUID> findWithExpiredContent(
            Instant cutoff, Collection<MessageStatus> statuses, Limit limit);

    /** Clears render data and tracked links; the subject and all statistics are kept. */
    @Modifying
    @Query(
            "update Message m set m.renderData = null, m.links = null, m.version = m.version + 1"
                    + " where m.id in :ids and m.status in :statuses")
    int clearContent(Collection<UUID> ids, Collection<MessageStatus> statuses);
}
