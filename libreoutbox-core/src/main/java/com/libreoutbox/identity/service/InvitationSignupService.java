// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import com.libreoutbox.identity.api.dto.InvitationSignupRequest;
import com.libreoutbox.identity.entity.User;
import com.libreoutbox.workspaces.service.InvitationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lets an invited person without an account register through the invitation, even when self sign-up
 * is disabled. The account email is the invited email; possessing the token proves access to that
 * inbox, so the email counts as verified.
 */
@Service
@RequiredArgsConstructor
public class InvitationSignupService {
    private final InvitationService invitations;
    private final UserService users;

    @Transactional
    public User register(InvitationSignupRequest request) {
        String email = invitations.pendingEmail(request.token());
        User user = users.register(email, request.password(), request.displayName());
        user.setEmailVerified(true);
        invitations.accept(user.getId(), request.token());

        return user;
    }
}
