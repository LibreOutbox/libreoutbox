// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.repository;

import com.libreoutbox.identity.entity.ExternalIdentityLink;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Links between external identities and local users. */
public interface ExternalIdentityLinkRepository extends JpaRepository<ExternalIdentityLink, UUID> {
    Optional<ExternalIdentityLink> findByIssuerAndSubject(String issuer, String subject);
}
