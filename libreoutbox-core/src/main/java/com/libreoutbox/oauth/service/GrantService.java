// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.service;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.directory.UserDirectory;
import com.libreoutbox.common.directory.UserDirectory.UserSummary;
import com.libreoutbox.common.directory.WorkspaceDirectory;
import com.libreoutbox.common.directory.WorkspaceDirectory.WorkspaceInfo;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.security.WorkspaceRoleLookup;
import com.libreoutbox.oauth.api.dto.ConnectedClientResponse;
import com.libreoutbox.oauth.api.dto.OAuthGrantResponse;
import com.libreoutbox.oauth.api.dto.OAuthGrantWorkspaceResponse;
import com.libreoutbox.oauth.api.dto.OAuthWorkspaceAccessRemovedResponse;
import com.libreoutbox.oauth.entity.OAuthClient;
import com.libreoutbox.oauth.entity.OAuthGrant;
import com.libreoutbox.oauth.entity.OAuthGrantWorkspace;
import com.libreoutbox.oauth.mapper.OAuthMapper;
import com.libreoutbox.oauth.model.AccessTokenClaims;
import com.libreoutbox.oauth.model.GrantRevocationReason;
import com.libreoutbox.oauth.model.OAuthScopes;
import com.libreoutbox.oauth.repository.OAuthAccessTokenRepository;
import com.libreoutbox.oauth.repository.OAuthClientRepository;
import com.libreoutbox.oauth.repository.OAuthGrantRepository;
import com.libreoutbox.oauth.repository.OAuthGrantSpecifications;
import com.libreoutbox.oauth.repository.OAuthGrantWorkspaceRepository;
import com.libreoutbox.oauth.repository.OAuthRefreshTokenRepository;
import com.libreoutbox.spi.oauth.AccessTokenGrant;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Grants (connections) of OAuth clients: checking the grant of an access token on every request,
 * creating or updating a user's connection when a client redeems its authorization code, and the
 * dashboard's management of connections, by their users (all their workspaces) and by workspace
 * administrators (only their workspace).
 *
 * <p>A connection has one or more workspaces. Removing a workspace takes effect on the next tool
 * call, because the workspaces are read on every request; a connection left without workspaces is
 * revoked. Administrators never see or change a connection's other workspaces.
 */
@Service
public class GrantService {
    private static final Duration LAST_USED_GRANULARITY = Duration.ofMinutes(1);
    private static final Duration ENDED_RETENTION = Duration.ofDays(30);
    private static final int REMOVAL_BATCH = 500;
    static final String AUDIT_TARGET = "oauth_grant";
    static final String WORKSPACE_ADDED = "oauth.grant.workspace_added";
    static final String WORKSPACE_REMOVED = "oauth.grant.workspace_removed";

    private final OAuthGrantRepository grants;
    private final OAuthGrantWorkspaceRepository grantWorkspaces;
    private final OAuthRefreshTokenRepository refreshTokens;
    private final OAuthAccessTokenRepository accessTokens;
    private final OAuthClientRepository clients;
    private final UserDirectory users;
    private final WorkspaceDirectory workspaces;
    private final WorkspaceRoleLookup roles;
    private final AuditService audit;
    private final Clock clock;

    public GrantService(
            OAuthGrantRepository grants,
            OAuthGrantWorkspaceRepository grantWorkspaces,
            OAuthRefreshTokenRepository refreshTokens,
            OAuthAccessTokenRepository accessTokens,
            OAuthClientRepository clients,
            UserDirectory users,
            WorkspaceDirectory workspaces,
            WorkspaceRoleLookup roles,
            AuditService audit,
            Clock clock) {
        this.grants = grants;
        this.grantWorkspaces = grantWorkspaces;
        this.refreshTokens = refreshTokens;
        this.accessTokens = accessTokens;
        this.clients = clients;
        this.users = users;
        this.workspaces = workspaces;
        this.roles = roles;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * The grant of a verified access token with its user and current workspaces, when it is active,
     * its user's account is active and it still has a workspace; the token's scopes are limited to
     * the grant's. Records the use at most once a minute.
     */
    @Transactional
    public Optional<AccessTokenGrant> activeGrant(AccessTokenClaims claims) {
        Instant now = clock.instant();
        Optional<OAuthGrant> grant =
                grants.findById(claims.grantId())
                        .filter(g -> g.isActive(now))
                        .filter(g -> users.isActive(g.getUserId()));

        if (grant.isEmpty()) {
            return Optional.empty();
        }

        List<UUID> workspaceIds = grantWorkspaces.findWorkspaceIds(grant.get().getId());

        if (workspaceIds.isEmpty()) {
            return Optional.empty();
        }

        Set<Permission> scopes = EnumSet.noneOf(Permission.class);
        scopes.addAll(claims.scopes());
        scopes.retainAll(OAuthScopes.parse(grant.get().getScopes()));
        grants.touch(grant.get().getId(), now, now.minus(LAST_USED_GRANULARITY));

        return Optional.of(
                new AccessTokenGrant(
                        grant.get().getUserId(),
                        claims.grantId(),
                        Set.copyOf(workspaceIds),
                        scopes.stream().map(Permission::value).collect(Collectors.toSet())));
    }

    /**
     * The user's connection to a client after a consent: their active grant of the client, updated
     * to the consented scopes and workspaces (consenting again replaces both), or a new grant.
     * Workspaces the user no longer belongs to are left out.
     */
    @Transactional
    public OAuthGrant connect(
            UUID clientId,
            UUID userId,
            String scopes,
            Collection<UUID> workspaceIds,
            String resource,
            Instant expiresAt) {
        OAuthGrant grant =
                activeGrantOf(userId, clientId)
                        .orElseGet(() ->
                                grants.save(
                                        new OAuthGrant(
                                                clientId, userId, scopes, resource, expiresAt)));
        grant.setScopes(scopes);
        grant.setExpiresAt(expiresAt);
        replaceWorkspaces(grant, memberWorkspaces(userId, workspaceIds), false);

        return grant;
    }

    /** Whether the user still belongs to at least one of the grant's workspaces. */
    @Transactional(readOnly = true)
    public boolean hasMemberWorkspace(OAuthGrant grant) {
        return isMemberOfAny(grant.getUserId(), grantWorkspaces.findWorkspaceIds(grant.getId()));
    }

    /** Whether the user's account is active; disabled users obtain no tokens. */
    @Transactional(readOnly = true)
    public boolean isUserActive(UUID userId) {
        return users.isActive(userId);
    }

    /** Whether the user belongs to at least one of the workspaces. */
    @Transactional(readOnly = true)
    public boolean isMemberOfAny(UUID userId, Collection<UUID> workspaceIds) {
        return workspaceIds.stream().anyMatch(id -> roles.roleOf(userId, id).isPresent());
    }

    /** The user's active grant of a client (normally at most one), for a repeated consent. */
    @Transactional(readOnly = true)
    public Optional<OAuthGrant> activeGrantOf(UUID userId, UUID clientId) {
        return grants.findActiveOfUserAndClient(userId, clientId, clock.instant()).stream()
                .findFirst();
    }

    @Transactional(readOnly = true)
    public Set<UUID> workspaceIdsOf(UUID grantId) {
        return new LinkedHashSet<>(grantWorkspaces.findWorkspaceIds(grantId));
    }

    // The user's own connections

    @Transactional(readOnly = true)
    public PageResponse<OAuthGrantResponse> listForUser(UUID userId, Pageable pageable) {
        return toResponses(grants.findActiveOfUser(userId, clock.instant(), pageable), null);
    }

    @Transactional(readOnly = true)
    public OAuthGrantResponse getOwn(UUID userId, UUID grantId) {
        OAuthGrant grant =
                grants.findById(grantId)
                        .filter(g -> g.getUserId().equals(userId))
                        .filter(g -> g.isActive(clock.instant()))
                        .orElseThrow(() -> ApiException.notFound("Connection"));

        return toResponse(grant, null);
    }

    /**
     * Replaces the workspaces of one of the user's connections. Added workspaces must be ones the
     * user belongs to; a workspace can be removed even after the user left it.
     */
    @Transactional
    public OAuthGrantResponse updateOwnWorkspaces(
            UUID userId, UUID grantId, Collection<UUID> workspaceIds) {
        OAuthGrant grant =
                grants.findLockedByIdAndUserId(grantId, userId)
                        .filter(g -> g.isActive(clock.instant()))
                        .orElseThrow(() -> ApiException.notFound("Connection"));
        Set<UUID> current = workspaceIdsOf(grant.getId());
        Set<UUID> requested = new LinkedHashSet<>(workspaceIds);

        for (UUID workspaceId : requested) {
            if (!current.contains(workspaceId) && roles.roleOf(userId, workspaceId).isEmpty()) {
                throw ApiException.invalidField(
                        "workspaceIds",
                        "NOT_A_MEMBER",
                        "contains a workspace you do not belong to");
            }
        }

        replaceWorkspaces(grant, requested, true);

        return toResponse(grant, null);
    }

    /** A user revokes one of their own connections. */
    @Transactional
    public void revokeOwn(UUID userId, UUID grantId) {
        OAuthGrant grant =
                grants.findLockedByIdAndUserId(grantId, userId)
                        .orElseThrow(() -> ApiException.notFound("Connection"));
        revoke(grant, GrantRevocationReason.USER);
    }

    // Workspace administration

    /** Active connections with access to the workspace, optionally of one client and/or user. */
    @Transactional(readOnly = true)
    public PageResponse<OAuthGrantResponse> listForWorkspace(
            UUID workspaceId, UUID clientId, UUID userId, Pageable pageable) {
        return toResponses(
                grants.findAll(
                        OAuthGrantSpecifications.activeInWorkspace(
                                workspaceId, clientId, userId, clock.instant()),
                        pageable),
                workspaceId);
    }

    /** One active connection with access to the workspace. */
    @Transactional(readOnly = true)
    public OAuthGrantResponse getInWorkspace(UUID workspaceId, UUID grantId) {
        return toResponse(activeInWorkspace(workspaceId, grantId), workspaceId);
    }

    /** Clients with active connections to the workspace, most recently used first. */
    @Transactional(readOnly = true)
    public List<ConnectedClientResponse> connectedClients(UUID workspaceId) {
        List<Object[]> rows = grants.summarizeActiveByClient(workspaceId, clock.instant());
        Map<UUID, OAuthClient> byId =
                clients.findByIdIn(rows.stream().map(row -> (UUID) row[0]).toList()).stream()
                        .collect(Collectors.toMap(OAuthClient::getId, Function.identity()));

        return rows.stream()
                .filter(row -> byId.containsKey((UUID) row[0]))
                .map(row ->
                        new ConnectedClientResponse(
                                OAuthMapper.toSummary(byId.get((UUID) row[0])),
                                (Long) row[1],
                                (Instant) row[2]))
                .sorted(
                        Comparator.comparing(
                                ConnectedClientResponse::lastUsedAt,
                                Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    /**
     * A workspace administrator removes the workspace from one connection; the user keeps access to
     * their other workspaces. A connection left without workspaces is revoked.
     */
    @Transactional
    public OAuthWorkspaceAccessRemovedResponse removeWorkspace(UUID workspaceId, UUID grantId) {
        int revoked =
                removeWorkspace(
                        workspaceId, List.of(activeInWorkspace(workspaceId, grantId).getId()));

        return new OAuthWorkspaceAccessRemovedResponse(1, revoked);
    }

    /** A workspace administrator removes the workspace from every connection of a client. */
    @Transactional
    public OAuthWorkspaceAccessRemovedResponse removeWorkspaceFromClient(
            UUID workspaceId, UUID clientId) {
        List<OAuthGrant> active =
                grants.findActiveOfClientInWorkspace(workspaceId, clientId, clock.instant());

        if (active.isEmpty()) {
            throw ApiException.notFound("Connected client");
        }

        int revoked = removeWorkspace(workspaceId, active.stream().map(OAuthGrant::getId).toList());

        return new OAuthWorkspaceAccessRemovedResponse(active.size(), revoked);
    }

    /**
     * A workspace administrator removes the workspace from every connection, in bounded batches of
     * bulk statements.
     */
    @Transactional
    public OAuthWorkspaceAccessRemovedResponse removeWorkspaceFromAll(UUID workspaceId) {
        Instant now = clock.instant();
        PageRequest batch = PageRequest.of(0, REMOVAL_BATCH);
        int connections = 0;
        int revoked = 0;
        List<UUID> ids = grants.findActiveIdsInWorkspace(workspaceId, now, batch);

        while (!ids.isEmpty()) {
            connections += ids.size();
            revoked += removeWorkspace(workspaceId, ids);
            ids = grants.findActiveIdsInWorkspace(workspaceId, now, batch);
        }

        return new OAuthWorkspaceAccessRemovedResponse(connections, revoked);
    }

    // Revocation and cleanup

    /** Revokes the grant and deletes its refresh tokens; access tokens stop working at once. */
    @Transactional
    public void revoke(OAuthGrant grant, GrantRevocationReason reason) {
        if (grant.getRevokedAt() != null) {
            return;
        }

        grant.revoke(clock.instant(), reason);
        refreshTokens.deleteByGrantId(grant.getId());
        accessTokens.deleteByGrantId(grant.getId());
        String action = auditAction(reason);
        grantWorkspaces
                .findWorkspaceIds(grant.getId())
                .forEach(workspaceId ->
                        audit.record(workspaceId, action, AUDIT_TARGET, grant.getId()));
    }

    /** Deletes grants that ended more than a month ago (their tokens cascade). */
    @Transactional
    public int deleteEnded() {
        return grants.deleteEnded(clock.instant().minus(ENDED_RETENTION));
    }

    /**
     * Removes the workspace from the grants with bulk statements and revokes those left without a
     * workspace (deleting their tokens); returns how many were revoked.
     */
    private int removeWorkspace(UUID workspaceId, List<UUID> grantIds) {
        grantWorkspaces.deleteWorkspaceOfGrants(workspaceId, grantIds);
        audit.recordAll(workspaceId, WORKSPACE_REMOVED, AUDIT_TARGET, grantIds);
        List<UUID> orphaned = grants.findIdsWithoutWorkspaces(grantIds);

        if (orphaned.isEmpty()) {
            return 0;
        }

        grants.revokeAll(orphaned, clock.instant(), GrantRevocationReason.ADMIN);
        refreshTokens.deleteByGrantIds(orphaned);
        accessTokens.deleteByGrantIds(orphaned);

        return orphaned.size();
    }

    /** Sets the grant's workspaces to {@code wanted}, recording removals (and additions). */
    private void replaceWorkspaces(OAuthGrant grant, Set<UUID> wanted, boolean recordAdditions) {
        Set<UUID> current = workspaceIdsOf(grant.getId());
        Set<UUID> removed = new LinkedHashSet<>(current);
        removed.removeAll(wanted);
        Instant now = clock.instant();

        if (!removed.isEmpty()) {
            grantWorkspaces.deleteWorkspaces(grant.getId(), removed);
            removed.forEach(id -> audit.record(id, WORKSPACE_REMOVED, AUDIT_TARGET, grant.getId()));
        }

        for (UUID workspaceId : wanted) {
            if (!current.contains(workspaceId)) {
                grantWorkspaces.save(new OAuthGrantWorkspace(grant.getId(), workspaceId, now));

                if (recordAdditions) {
                    audit.record(workspaceId, WORKSPACE_ADDED, AUDIT_TARGET, grant.getId());
                }
            }
        }
    }

    private Set<UUID> memberWorkspaces(UUID userId, Collection<UUID> workspaceIds) {
        return workspaceIds.stream()
                .filter(id -> roles.roleOf(userId, id).isPresent())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private OAuthGrant activeInWorkspace(UUID workspaceId, UUID grantId) {
        return grants.findActiveInWorkspace(grantId, workspaceId, clock.instant())
                .orElseThrow(() -> ApiException.notFound("Connection"));
    }

    private OAuthGrantResponse toResponse(OAuthGrant grant, UUID onlyWorkspace) {
        return toResponses(new PageImpl<>(List.of(grant)), onlyWorkspace).items().getFirst();
    }

    /**
     * Maps grants with their clients, users and workspaces; {@code onlyWorkspace} limits the
     * workspaces shown to the administrator's own (null shows all, for the user).
     */
    private PageResponse<OAuthGrantResponse> toResponses(
            Page<OAuthGrant> page, UUID onlyWorkspace) {
        List<OAuthGrant> content = page.getContent();
        Map<UUID, OAuthClient> byId =
                clients.findByIdIn(content.stream().map(OAuthGrant::getClientId).toList()).stream()
                        .collect(Collectors.toMap(OAuthClient::getId, Function.identity()));
        Map<UUID, UserSummary> people =
                users.findAll(content.stream().map(OAuthGrant::getUserId).toList());
        Map<UUID, List<OAuthGrantWorkspace>> granted =
                grantWorkspaces
                        .findByGrantIds(content.stream().map(OAuthGrant::getId).toList())
                        .stream()
                        .filter(w ->
                                onlyWorkspace == null || onlyWorkspace.equals(w.getWorkspaceId()))
                        .collect(Collectors.groupingBy(OAuthGrantWorkspace::getGrantId));
        Map<UUID, Optional<WorkspaceInfo>> names = new HashMap<>();

        return PageResponse.of(
                page,
                grant ->
                        OAuthMapper.toGrant(
                                grant,
                                byId.get(grant.getClientId()),
                                people.get(grant.getUserId()),
                                granted.getOrDefault(grant.getId(), List.of()).stream()
                                        .map(w -> workspace(w, names))
                                        .flatMap(Optional::stream)
                                        .sorted(
                                                Comparator.comparing(
                                                        OAuthGrantWorkspaceResponse::name))
                                        .toList()));
    }

    /** The response of a grant's workspace, unless the workspace was deleted. */
    private Optional<OAuthGrantWorkspaceResponse> workspace(
            OAuthGrantWorkspace row, Map<UUID, Optional<WorkspaceInfo>> names) {
        return names.computeIfAbsent(row.getWorkspaceId(), workspaces::find)
                .map(info ->
                        new OAuthGrantWorkspaceResponse(
                                info.id(), info.name(), row.getCreatedAt()));
    }

    private static String auditAction(GrantRevocationReason reason) {
        return switch (reason) {
            case USER, ADMIN -> "oauth.grant.revoked";
            case CLIENT -> "oauth.grant.revoked_by_client";
            case REFRESH_TOKEN_REUSE, CODE_REUSE -> "oauth.grant.revoked_token_reuse";
        };
    }
}
