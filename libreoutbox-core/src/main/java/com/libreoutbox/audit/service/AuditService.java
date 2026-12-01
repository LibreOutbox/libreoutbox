// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audit.service;

import com.libreoutbox.audit.api.dto.AuditActorResponse;
import com.libreoutbox.audit.api.dto.AuditEventResponse;
import com.libreoutbox.audit.entity.AuditEvent;
import com.libreoutbox.audit.repository.AuditEventRepository;
import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.KeysetCursor;
import com.libreoutbox.common.api.KeysetPages;
import com.libreoutbox.common.api.ListFilters;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.PaginationProperties;
import com.libreoutbox.common.directory.OAuthClientDirectory;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.PrincipalType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Records and lists audit events; the actor is the current principal (null for system actions). */
@Service
@RequiredArgsConstructor
public class AuditService {
    private static final String CREATED_AT = "createdAt";
    private static final int MAX_CLIENT_NAME = 200;

    private final AuditEventRepository events;
    private final PaginationProperties pagination;
    private final AuditActors actors;
    private final ObjectProvider<OAuthClientDirectory> clients;

    /**
     * Records an action of the current principal (none: the system). For MCP clients the client's
     * name is kept with the event, because grants are deleted after they end.
     */
    @Transactional
    public void record(UUID workspaceId, String action, String targetType, Object targetId) {
        LibreOutboxPrincipal actor = CurrentPrincipal.find().orElse(null);
        events.save(
                event(
                        workspaceId,
                        actor,
                        clientName(workspaceId, actor),
                        action,
                        targetType,
                        targetId));
    }

    /** Records the same action of the current principal for several targets in one batch. */
    @Transactional
    public void recordAll(
            UUID workspaceId, String action, String targetType, Collection<?> targetIds) {
        if (targetIds.isEmpty()) {
            return;
        }

        LibreOutboxPrincipal actor = CurrentPrincipal.find().orElse(null);
        String clientName = clientName(workspaceId, actor);
        List<AuditEvent> batch = new ArrayList<>(targetIds.size());

        for (Object targetId : targetIds) {
            batch.add(event(workspaceId, actor, clientName, action, targetType, targetId));
        }

        events.saveAll(batch);
    }

    private static AuditEvent event(
            UUID workspaceId,
            LibreOutboxPrincipal actor,
            String clientName,
            String action,
            String targetType,
            Object targetId) {
        UUID actorId =
                actor == null
                        ? null
                        : actor.credentialId() != null ? actor.credentialId() : actor.userId();

        return new AuditEvent(
                workspaceId,
                actor == null ? null : actor.type(),
                actorId,
                actor == null ? null : actor.userId(),
                clientName,
                action,
                targetType,
                targetId == null ? null : targetId.toString());
    }

    private String clientName(UUID workspaceId, LibreOutboxPrincipal actor) {
        if (actor == null
                || actor.type() != PrincipalType.OAUTH_CLIENT
                || actor.credentialId() == null) {
            return null;
        }

        OAuthClientDirectory directory = clients.getIfAvailable();

        return directory == null
                ? null
                : directory
                        .clientName(workspaceId, actor.credentialId())
                        .map(name ->
                                name.length() > MAX_CLIENT_NAME
                                        ? name.substring(0, MAX_CLIENT_NAME)
                                        : name)
                        .orElse(null);
    }

    /**
     * A cursor page of the workspace's audit events, newest first (ix_audit_events_workspace), with
     * display-ready actors resolved in two batch lookups per page.
     */
    @Transactional(readOnly = true)
    public PageResponse<AuditEventResponse> list(UUID workspaceId, CursorRequest paging) {
        int limit = paging.limit(pagination);
        Specification<AuditEvent> filter =
                ListFilters.inWorkspace(
                        workspaceId,
                        paging.after()
                                .map(cursor -> cursor.<AuditEvent>after(CREATED_AT))
                                .orElse(null));
        List<AuditEvent> found =
                events.findBy(
                        filter,
                        query ->
                                query.sortBy(KeysetCursor.newestFirst(CREATED_AT))
                                        .limit(limit + 1)
                                        .all());

        Map<UUID, AuditActorResponse> actorsById = actors.resolve(workspaceId, found);

        return KeysetPages.of(
                found,
                limit,
                AuditEvent::getCreatedAt,
                AuditEvent::getId,
                event ->
                        new AuditEventResponse(
                                event.getId(),
                                actorsById.get(event.getId()),
                                event.getAction(),
                                event.getTargetType(),
                                event.getTargetId(),
                                event.getCreatedAt()));
    }
}
