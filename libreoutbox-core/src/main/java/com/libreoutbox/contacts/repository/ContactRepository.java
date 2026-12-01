// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.repository;

import com.libreoutbox.contacts.entity.Contact;
import com.libreoutbox.contacts.model.ContactSnapshot;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

/** Contacts. Every lookup is scoped to a workspace. */
public interface ContactRepository
        extends JpaRepository<Contact, UUID>, JpaSpecificationExecutor<Contact> {
    String SCAN_SELECT =
            "select new com.libreoutbox.contacts.model.ContactSnapshot(c.id, c.workspaceId,"
                    + " c.email, c.externalId, c.subscribed, c.status, c.attributes, c.createdAt,"
                    + " c.updatedAt) from Contact c";

    Optional<Contact> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    List<Contact> findByWorkspaceIdAndIdIn(UUID workspaceId, Collection<UUID> ids);

    /** Loads the contact with a row lock so concurrent attribute merges cannot lose updates. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Contact> findLockedByIdAndWorkspaceId(UUID id, UUID workspaceId);

    Optional<Contact> findByWorkspaceIdAndEmail(UUID workspaceId, String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Contact> findLockedByWorkspaceIdAndEmail(UUID workspaceId, String email);

    Optional<Contact> findByWorkspaceIdAndExternalId(UUID workspaceId, String externalId);

    boolean existsByWorkspaceIdAndEmailAndIdNot(UUID workspaceId, String email, UUID id);

    boolean existsByWorkspaceIdAndExternalIdAndIdNot(UUID workspaceId, String externalId, UUID id);

    Page<Contact> findByWorkspaceId(UUID workspaceId, Pageable pageable);

    /**
     * First batch of a keyset scan in id order, as snapshots: a projection loads no managed
     * entities, so long scans do not grow the persistence context of the caller's transaction.
     */
    @Query(SCAN_SELECT + " where c.workspaceId = :workspaceId order by c.id asc")
    List<ContactSnapshot> scanFirst(UUID workspaceId, Limit limit);

    /** Next batch of a keyset scan; stable while contacts are added or removed concurrently. */
    @Query(
            SCAN_SELECT
                    + " where c.workspaceId = :workspaceId and c.id > :afterId order by c.id asc")
    List<ContactSnapshot> scanAfter(UUID workspaceId, UUID afterId, Limit limit);

    long countByWorkspaceId(UUID workspaceId);
}
