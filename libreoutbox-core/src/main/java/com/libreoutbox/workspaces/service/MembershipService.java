// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.service;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.api.dto.PageMetadata;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.directory.UserDirectory;
import com.libreoutbox.common.directory.UserDirectory.UserSummary;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.security.Role;
import com.libreoutbox.workspaces.api.dto.MemberResponse;
import com.libreoutbox.workspaces.entity.Membership;
import com.libreoutbox.workspaces.repository.MembershipRepository;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Member management. Rules: only owners manage owners, admins manage everyone else, a workspace
 * always keeps at least one owner, and members cannot change their own role. Role changes and
 * removals lock the workspace row first, so the owner rule holds across concurrent changes.
 */
@Service
@RequiredArgsConstructor
public class MembershipService {
    /** Audit target type of members (the target id is the user id). */
    static final String AUDIT_TARGET = "member";

    private final MembershipRepository memberships;
    private final UserDirectory users;
    private final WorkspaceService workspaces;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public PageResponse<MemberResponse> list(UUID workspaceId, Pageable pageable) {
        workspaces.requireActive(workspaceId);
        Page<Membership> members = memberships.findByWorkspaceId(workspaceId, pageable);
        Map<UUID, UserSummary> profiles =
                users.findAll(members.getContent().stream().map(Membership::getUserId).toList());
        List<MemberResponse> items =
                members.getContent().stream()
                        .filter(member -> profiles.containsKey(member.getUserId()))
                        .map(member -> toResponse(member, profiles.get(member.getUserId())))
                        .toList();

        return new PageResponse<>(
                items,
                new PageMetadata(
                        members.getNumber(),
                        members.getSize(),
                        members.getTotalElements(),
                        members.hasNext(),
                        null));
    }

    @Transactional
    public MemberResponse changeRole(UUID workspaceId, UUID actorId, UUID userId, Role newRole) {
        if (actorId.equals(userId)) {
            throw ApiException.forbidden("You cannot change your own role.");
        }

        workspaces.lockActive(workspaceId);
        Membership actor = requireMember(workspaceId, actorId);
        Membership target = requireMember(workspaceId, userId);
        requireCanManage(actor.getRole(), target.getRole());
        requireCanManage(actor.getRole(), newRole);

        if (target.getRole() == Role.OWNER && newRole != Role.OWNER) {
            requireAnotherOwner(workspaceId);
        }

        target.setRole(newRole);
        audit.record(workspaceId, "member.role_changed", AUDIT_TARGET, userId);

        return toResponse(target, users.find(userId).orElseThrow());
    }

    /** Removes a member; members may also remove themselves (leave), except the last owner. */
    @Transactional
    public void remove(UUID workspaceId, UUID actorId, UUID userId) {
        workspaces.lockActive(workspaceId);
        Membership target = requireMember(workspaceId, userId);

        if (!actorId.equals(userId)) {
            requireCanManage(requireMember(workspaceId, actorId).getRole(), target.getRole());
        }

        if (target.getRole() == Role.OWNER) {
            requireAnotherOwner(workspaceId);
        }

        memberships.delete(target);
        audit.record(
                workspaceId,
                actorId.equals(userId) ? "member.left" : "member.removed",
                AUDIT_TARGET,
                userId);
    }

    @Transactional
    public void add(UUID workspaceId, UUID userId, Role role) {
        if (memberships.findByWorkspaceIdAndUserId(workspaceId, userId).isPresent()) {
            throw ApiException.conflict("You are already a member of this workspace.");
        }

        memberships.save(new Membership(workspaceId, userId, role));
    }

    private Membership requireMember(UUID workspaceId, UUID userId) {
        return memberships
                .findByWorkspaceIdAndUserId(workspaceId, userId)
                .orElseThrow(() -> ApiException.notFound("Member"));
    }

    private static void requireCanManage(Role actor, Role target) {
        if (!actor.canAssign(target)) {
            throw ApiException.forbidden(
                    "Your role cannot manage " + target.name().toLowerCase(Locale.ROOT) + "s.");
        }
    }

    private void requireAnotherOwner(UUID workspaceId) {
        if (memberships.countByWorkspaceIdAndRole(workspaceId, Role.OWNER) <= 1) {
            throw ApiException.conflict("A workspace must keep at least one owner.");
        }
    }

    private static MemberResponse toResponse(Membership membership, UserSummary user) {
        return new MemberResponse(
                membership.getUserId(),
                user.email(),
                user.displayName(),
                membership.getRole(),
                membership.getCreatedAt());
    }
}
