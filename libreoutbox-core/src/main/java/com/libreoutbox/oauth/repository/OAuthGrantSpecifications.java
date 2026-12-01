// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.repository;

import com.libreoutbox.oauth.entity.OAuthGrant;
import com.libreoutbox.oauth.entity.OAuthGrantWorkspace;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/** Filters of grant listings; always scoped to a workspace and to active grants. */
public final class OAuthGrantSpecifications {
    private OAuthGrantSpecifications() {}

    /** Active grants with access to the workspace, optionally of one client and/or one user. */
    public static Specification<OAuthGrant> activeInWorkspace(
            UUID workspaceId, UUID clientId, UUID userId, Instant now) {
        Specification<OAuthGrant> active =
                (root, query, cb) -> {
                    Subquery<Integer> granted = query.subquery(Integer.class);
                    Root<OAuthGrantWorkspace> workspace = granted.from(OAuthGrantWorkspace.class);
                    granted.select(cb.literal(1))
                            .where(
                                    cb.equal(workspace.get("key").get("grantId"), root.get("id")),
                                    cb.equal(workspace.get("key").get("workspaceId"), workspaceId));

                    return cb.and(
                            cb.exists(granted),
                            cb.isNull(root.get("revokedAt")),
                            cb.greaterThan(root.get("expiresAt"), now));
                };

        if (clientId != null) {
            active = active.and((root, query, cb) -> cb.equal(root.get("clientId"), clientId));
        }

        if (userId != null) {
            active = active.and((root, query, cb) -> cb.equal(root.get("userId"), userId));
        }

        return active;
    }
}
