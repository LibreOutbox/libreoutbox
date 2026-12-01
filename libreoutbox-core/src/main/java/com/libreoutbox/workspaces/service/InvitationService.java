// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.service;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.crypto.SecureTokens;
import com.libreoutbox.common.directory.UserDirectory;
import com.libreoutbox.common.directory.UserDirectory.UserSummary;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.security.Role;
import com.libreoutbox.common.validation.EmailAddresses;
import com.libreoutbox.spi.events.MemberJoinedEvent;
import com.libreoutbox.workspaces.api.dto.CreatedInvitationResponse;
import com.libreoutbox.workspaces.api.dto.InvitationLookupResponse;
import com.libreoutbox.workspaces.api.dto.InvitationResponse;
import com.libreoutbox.workspaces.entity.Invitation;
import com.libreoutbox.workspaces.repository.InvitationRepository;
import com.libreoutbox.workspaces.repository.MembershipRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Invitations by email. The secret token is returned once inside the accept URL (to share it out of
 * band); only its hash is stored. Accepting requires the signed-in user's email to equal the
 * invited email, so a leaked link alone does not grant access to a different account.
 */
@Service
@RequiredArgsConstructor
public class InvitationService {
    /** Path of the dashboard's accept page, followed by the token. */
    static final String ACCEPT_PATH = "/invitations/accept?token=";

    /** Audit target type of invitations. */
    static final String AUDIT_TARGET = "invitation";

    private final InvitationRepository invitations;
    private final MembershipRepository memberships;
    private final MembershipService membershipService;
    private final WorkspaceService workspaces;
    private final UserDirectory users;
    private final LibreOutboxProperties properties;
    private final ApplicationEventPublisher events;
    private final AuditService audit;
    private final Clock clock;

    @Transactional
    public CreatedInvitationResponse create(
            UUID workspaceId, UUID inviterId, String email, Role role) {
        workspaces.requireActive(workspaceId);
        Role inviterRole =
                memberships
                        .findByWorkspaceIdAndUserId(workspaceId, inviterId)
                        .orElseThrow(() ->
                                ApiException.forbidden("You are not a member of this workspace."))
                        .getRole();

        if (!inviterRole.canAssign(role)) {
            throw ApiException.forbidden("Your role cannot invite " + role.name() + " members.");
        }

        String token = SecureTokens.urlSafe();
        Instant expiresAt = clock.instant().plus(properties.identity().invitationTtl());
        Invitation invitation =
                invitations.saveAndFlush(
                        new Invitation(
                                workspaceId,
                                EmailAddresses.normalize(email),
                                role,
                                Hashes.sha256Hex(token),
                                inviterId,
                                expiresAt));
        audit.record(workspaceId, "invitation.created", AUDIT_TARGET, invitation.getId());

        return new CreatedInvitationResponse(toResponse(invitation), acceptUrl(token));
    }

    @Transactional(readOnly = true)
    public PageResponse<InvitationResponse> listPending(UUID workspaceId, Pageable pageable) {
        return PageResponse.of(
                invitations.findByWorkspaceIdAndAcceptedAtIsNullAndRevokedAtIsNullAndExpiresAtAfter(
                        workspaceId, clock.instant(), pageable),
                InvitationService::toResponse);
    }

    @Transactional
    public void revoke(UUID workspaceId, UUID invitationId) {
        Invitation invitation =
                invitations
                        .findByIdAndWorkspaceId(invitationId, workspaceId)
                        .orElseThrow(() -> ApiException.notFound("Invitation"));
        invitation.setRevokedAt(clock.instant());
        audit.record(workspaceId, "invitation.revoked", AUDIT_TARGET, invitationId);
    }

    /**
     * The pending invitation with the token, for the dashboard's accept page (public: the token is
     * the credential).
     */
    @Transactional(readOnly = true)
    public InvitationLookupResponse lookup(String token) {
        Invitation invitation = requirePending(token);
        String workspaceName = workspaces.requireActive(invitation.getWorkspaceId()).getName();

        return new InvitationLookupResponse(
                workspaceName,
                invitation.getEmail(),
                invitation.getRole(),
                invitation.getExpiresAt());
    }

    private Invitation requirePending(String token) {
        Instant now = clock.instant();

        return invitations
                .findByTokenHash(Hashes.sha256Hex(token))
                .filter(candidate -> candidate.isPending(now))
                .orElseThrow(() -> ApiException.notFound("Invitation"));
    }

    /** The invited email of a pending invitation, for registering a new account through it. */
    @Transactional(readOnly = true)
    public String pendingEmail(String token) {
        return requirePending(token).getEmail();
    }

    /** Joins the workspace of the invitation; returns the workspace id. */
    @Transactional
    public UUID accept(UUID userId, String token) {
        Invitation invitation = requirePending(token);
        UserSummary user = users.find(userId).orElseThrow(() -> ApiException.notFound("User"));

        if (!invitation.getEmail().equals(user.email())) {
            throw ApiException.forbidden("This invitation was sent to a different email address.");
        }

        workspaces.requireActive(invitation.getWorkspaceId());
        membershipService.add(invitation.getWorkspaceId(), userId, invitation.getRole());
        invitation.setAcceptedAt(clock.instant());
        audit.record(
                invitation.getWorkspaceId(),
                "member.joined",
                MembershipService.AUDIT_TARGET,
                userId);
        events.publishEvent(
                new MemberJoinedEvent(
                        invitation.getWorkspaceId(), userId, invitation.getRole().name()));

        return invitation.getWorkspaceId();
    }

    /** The dashboard's accept page, which signs the person in or up and then accepts. */
    private String acceptUrl(String token) {
        return properties.dashboardBaseUrl() + ACCEPT_PATH + token;
    }

    private static InvitationResponse toResponse(Invitation invitation) {
        return new InvitationResponse(
                invitation.getId(),
                invitation.getEmail(),
                invitation.getRole(),
                invitation.getExpiresAt(),
                invitation.getCreatedAt());
    }
}
