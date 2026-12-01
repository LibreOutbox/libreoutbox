// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audit.service;

import com.libreoutbox.audit.api.dto.AuditActorResponse;
import com.libreoutbox.audit.entity.AuditEvent;
import com.libreoutbox.audit.model.AuditActorType;
import com.libreoutbox.common.directory.ApiKeyDirectory;
import com.libreoutbox.common.directory.ApiKeyDirectory.ApiKeySummary;
import com.libreoutbox.common.directory.UserDirectory;
import com.libreoutbox.common.directory.UserDirectory.UserSummary;
import com.libreoutbox.common.security.PrincipalType;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Turns the actors of a page of audit events into display data with two batch lookups (users and
 * API keys), never one per event.
 *
 * <p>Privacy: only users recorded as actors in this workspace's own audit events are resolved, and
 * an actor is recorded only while acting in the workspace (as a member, through an API key a member
 * created or through an MCP client a member authorized), so names and emails of people who never
 * were members are never shown. Deleted users and API keys are shown as "Deleted user" and "Deleted
 * API key".
 */
@Component
@RequiredArgsConstructor
class AuditActors {
    static final String SYSTEM = "System";
    static final String DELETED_USER = "Deleted user";
    static final String DELETED_API_KEY = "Deleted API key";
    static final String UNKNOWN_CLIENT = "an MCP client";

    private final UserDirectory users;

    /** Looked up lazily: the API key service records audit events itself. */
    private final ObjectProvider<ApiKeyDirectory> apiKeys;

    /** The actor of each event, by event id. */
    Map<UUID, AuditActorResponse> resolve(UUID workspaceId, Collection<AuditEvent> events) {
        Map<UUID, UserSummary> usersById = users.findAll(ids(events, AuditActors::userId));
        Map<UUID, ApiKeySummary> keysById =
                apiKeys.getObject().findAll(workspaceId, ids(events, AuditActors::apiKeyId));
        Map<UUID, AuditActorResponse> actors = new HashMap<>();
        events.forEach(event -> actors.put(event.getId(), actor(event, usersById, keysById)));

        return actors;
    }

    private static AuditActorResponse actor(
            AuditEvent event, Map<UUID, UserSummary> usersById, Map<UUID, ApiKeySummary> keys) {
        if (event.getActorType() == null) {
            return new AuditActorResponse(AuditActorType.SYSTEM, null, SYSTEM, null, null, null);
        }

        return switch (event.getActorType()) {
            case USER -> user(userId(event), usersById);
            case API_KEY -> apiKey(event.getActorId(), keys);
            case OAUTH_CLIENT -> client(event, usersById);
        };
    }

    private static AuditActorResponse user(UUID userId, Map<UUID, UserSummary> usersById) {
        UserSummary user = userId == null ? null : usersById.get(userId);

        return new AuditActorResponse(
                AuditActorType.USER,
                userId,
                user == null ? DELETED_USER : name(user),
                user == null ? null : user.email(),
                null,
                null);
    }

    private static AuditActorResponse apiKey(UUID keyId, Map<UUID, ApiKeySummary> keys) {
        ApiKeySummary key = keyId == null ? null : keys.get(keyId);

        return new AuditActorResponse(
                AuditActorType.API_KEY,
                keyId,
                key == null ? DELETED_API_KEY : key.name(),
                null,
                key == null ? null : key.prefix(),
                null);
    }

    private static AuditActorResponse client(AuditEvent event, Map<UUID, UserSummary> usersById) {
        UUID userId = event.getActorUserId();
        UserSummary user = userId == null ? null : usersById.get(userId);
        String clientName = event.getActorClientName();
        String person = user == null ? DELETED_USER : name(user);

        return new AuditActorResponse(
                AuditActorType.OAUTH_CLIENT,
                userId,
                person + " via " + (clientName == null ? UNKNOWN_CLIENT : clientName),
                user == null ? null : user.email(),
                null,
                clientName);
    }

    private static String name(UserSummary user) {
        return user.displayName() == null || user.displayName().isBlank()
                ? user.email()
                : user.displayName();
    }

    /** The person shown for the event: users and MCP clients' users; API keys show the key. */
    private static UUID userId(AuditEvent event) {
        if (event.getActorType() == PrincipalType.USER) {
            return Objects.requireNonNullElse(event.getActorUserId(), event.getActorId());
        }

        return event.getActorType() == PrincipalType.OAUTH_CLIENT ? event.getActorUserId() : null;
    }

    private static UUID apiKeyId(AuditEvent event) {
        return event.getActorType() == PrincipalType.API_KEY ? event.getActorId() : null;
    }

    private static Set<UUID> ids(Collection<AuditEvent> events, Function<AuditEvent, UUID> id) {
        return events.stream().map(id).filter(Objects::nonNull).collect(Collectors.toSet());
    }
}
